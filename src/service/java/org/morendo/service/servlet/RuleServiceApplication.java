/*
 * Copyright 2002-2010 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://ruleml-dev.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */

package org.morendo.service.servlet;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.morendo.rete.Function;
import org.morendo.rete.Rete;
import org.morendo.service.ClipsInitialData;
import org.morendo.service.ClipsRuleset;
import org.morendo.service.FunctionPackage;
import org.morendo.service.InitialData;
import org.morendo.service.Model;
import org.morendo.service.ObjectData;
import org.morendo.service.ObjectModel;
import org.morendo.service.RuleApplication;
import org.morendo.service.Ruleset;
import org.morendo.service.RulesetFacts;

import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

/**
 * The default implementation of RuleApplication interface. It does not manage or maintain engine
 * pools. Instead, it just defines the configuration properties a rule application may have.
 *
 * @author Peter Lin
 */
public class RuleServiceApplication implements RuleApplication {

    private transient Logger log = LogManager.getLogger(RuleServiceApplication.class);
    private String applicationName = null;
    private String version = null;
    private List<ObjectModel> models = null;
    private List<ObjectData> objectData = null;
    private List<ClipsInitialData> clipsData = null;
    private List<FunctionPackage> functionGroups = null;
    private List<ClipsRuleset> rulesets = new ArrayList<>();

    /**
     * FunctionGroup just lists the names; the instances each engine was given, to take them out of
     * it when they are loaded again.
     */
    private final Map<Rete, List<Object>> functionInstances =
            Collections.synchronizedMap(new WeakHashMap<>());

    private int minPool;
    private int maxPool;
    private long checkoutTimeout = 5000;
    private int initialPool;
    private int currentPoolCount;
    private URLClassLoader classloader = null;
    private static ObjectMapper mapper = new ObjectMapper();

    public RuleServiceApplication() {
        super();
    }

    /** A list the configuration left out is empty (a missing "models" threw NPE). */
    private static <T> List<T> orEmpty(List<T> list) {
        return list != null ? list : new ArrayList<>();
    }

    /**
     * Releases the class loader and the function instances; the configuration stays (clearing it
     * emptied the lists the configuration beans share).
     */
    public void close() {
        forgetInitialData();
        this.functionInstances.clear();
        if (this.classloader != null) {
            try {
                this.classloader.close();
            } catch (IOException e) {
                log.debug(e.toString(), e);
            }
            this.classloader = null;
        }
    }

    /**
     * Creates a new URLClassLoader using the URL's from the models, and functions. The initial data
     * depends on the model definitions and should not use any data that isn't declared in the
     * models.
     *
     * @return
     */
    protected URLClassLoader createURLClassLoader() {
        ArrayList<URL> urls = new ArrayList<>();
        if (this.models != null) {
            for (int idx = 0; idx < models.size(); idx++) {
                Model m = models.get(idx);
                if (m instanceof ObjectModel objectModel) {
                    (objectModel).setRuleApplication(this);
                }
                if (m.getURLObject() != null) {
                    urls.add(m.getURLObject());
                }
            }
        }
        // the initial data finds its classes through this loader too
        for (ObjectData objects : orEmpty(this.objectData)) {
            objects.setRuleApplication(this);
        }
        if (this.functionGroups != null) {
            for (int idx = 0; idx < functionGroups.size(); idx++) {
                org.morendo.service.FunctionPackage functionGroup = functionGroups.get(idx);
                if (functionGroup.getURLObject() != null) {
                    urls.add(functionGroup.getURLObject());
                }
            }
        }
        URL[] urllist = new URL[urls.size()];
        urllist = urls.toArray(urllist);
        return URLClassLoader.newInstance(urllist, RuleServiceApplication.class.getClassLoader());
    }

    public ClassLoader getClassLoaders() {
        return this.classloader;
    }

    public Class<?> findClass(String className) {
        try {
            return this.classloader.loadClass(className);
        } catch (ClassNotFoundException e) {
            log.debug(e.toString(), e);
            return null;
        }
    }

    /**
     * Method will initialize the engine in the following order. 1. the models 2. the function
     * groups 3. rulesets 4. initial data
     */
    public synchronized boolean initializeEngine(Rete engine) {
        // one class loader for the application, shared by its engines
        if (this.classloader == null) {
            this.classloader = createURLClassLoader();
        }
        if (this.classloader != null) {
            String step = "models";
            boolean init = this.loadModels(engine);
            if (init) {
                step = "function groups";
                init = this.loadFunctionGroups(engine);
            }
            if (init) {
                step = "rulesets";
                init = this.loadRulesets(engine);
            }
            if (init) {
                // what the rulesets asserted, for resetFacts to put back
                RulesetFacts.record(engine);
            }
            if (init) {
                step = "initial data";
                init = this.loadInitialData(engine);
            }
            if (!init) {
                log.error(
                        "application "
                                + getName()
                                + " "
                                + getVersion()
                                + ": loading the "
                                + step
                                + " failed; the engine is not usable");
            }
            return init;
        }
        return false;
    }

    /**
     * The current implementation iterates over the list of models and calls Model.loadModel(Rete).
     */
    public boolean loadModels(Rete engine) {
        boolean success = true;
        this.models = orEmpty(this.models);
        for (int idx = 0; idx < this.models.size(); idx++) {
            Model m = models.get(idx);
            try {
                m.loadModel(engine);
            } catch (RuntimeException e) {
                // a misspelled class was skipped, and the rules on it with it
                log.error(e.toString(), e);
                success = false;
            }
        }
        return success;
    }

    /**
     * The current implementation allows Function and FunctionGroup. This means users can group a
     * variety of functions or groups into a logical group. Within the rule engine, functions will
     * be added to the main group.
     */
    public boolean loadFunctionGroups(Rete engine) {
        List<Object> instances = new ArrayList<>();
        this.functionInstances.put(engine, instances);
        boolean success = true;
        this.functionGroups = orEmpty(this.functionGroups);
        for (int idx = 0; idx < this.functionGroups.size(); idx++) {
            org.morendo.service.FunctionPackage functionGroup = this.functionGroups.get(idx);
            String[] classnames = functionGroup.getClassNames();
            for (int fx = 0; fx < classnames.length; fx++) {
                String classname = classnames[fx];
                Class<?> clzz;
                try {
                    clzz = classloader.loadClass(classname);
                    if (clzz != null) {
                        Object data = clzz.getDeclaredConstructor().newInstance();
                        if (data instanceof org.morendo.rete.Function) {
                            Function func = (Function) data;
                            engine.declareFunction(func);
                        } else if (data instanceof org.morendo.rete.FunctionGroup) {
                            org.morendo.rete.FunctionGroup fGroup =
                                    (org.morendo.rete.FunctionGroup) data;
                            fGroup.loadFunctions(engine);
                        }
                        instances.add(data);
                    }
                } catch (ClassNotFoundException e) {
                    log.fatal(e.toString(), e);
                    success = false;
                    break;
                } catch (InstantiationException e) {
                    log.fatal(e.toString(), e);
                    success = false;
                    break;
                } catch (IllegalAccessException e) {
                    log.fatal(e.toString(), e);
                    success = false;
                    break;
                } catch (IllegalArgumentException e) {
                    log.fatal(e.toString(), e);
                    success = false;
                    break;
                } catch (InvocationTargetException e) {
                    log.fatal(e.toString(), e);
                    success = false;
                    break;
                } catch (NoSuchMethodException e) {
                    log.fatal(e.toString(), e);
                    success = false;
                    break;
                } catch (SecurityException e) {
                    log.fatal(e.toString(), e);
                    success = false;
                    break;
                }
            }
        }
        return success;
    }

    public boolean loadRulesets(Rete engine) {
        boolean success = true;
        this.rulesets = orEmpty(this.rulesets);
        for (int idx = 0; idx < this.rulesets.size(); idx++) {
            Ruleset ruleset = (Ruleset) this.rulesets.get(idx);
            success = ruleset.loadRuleset(engine);
            if (!success) {
                break;
            }
        }
        return success;
    }

    public boolean loadInitialData(Rete engine) {
        boolean success = true;
        if (this.objectData != null) {
            for (int idx = 0; idx < this.objectData.size(); idx++) {
                InitialData initialData = this.objectData.get(idx);
                success &= initialData.loadData(engine);
            }
        }
        if (this.clipsData != null) {
            for (int idx = 0; idx < this.clipsData.size(); idx++) {
                success &= this.clipsData.get(idx).loadData(engine);
            }
        }
        return success;
    }

    /**
     * Reinitialize calls close first to clear the application. Next it reloads the jar files in the
     * classloader and continues.
     */
    public boolean reinitializeEngine(Rete engine) {
        // the engine starts over from the configuration, which close() no longer clears
        engine.clearAll();
        return initializeEngine(engine);
    }

    /** */
    public boolean reloadFunctionGroups(Rete engine) {
        for (Object data : this.functionInstances.getOrDefault(engine, List.of())) {
            if (data instanceof org.morendo.rete.Function) {
                engine.removeFunction((Function) data);
            } else if (data instanceof org.morendo.rete.FunctionGroup) {
                engine.removeFunctionGroup((org.morendo.rete.FunctionGroup) data);
            }
        }
        return this.loadFunctionGroups(engine);
    }

    public boolean reloadRulesets(Rete engine) {
        // from the start: with only the rules cleared, the facts of the old ruleset stayed beside
        // those of the new, and a full restore put the old ones back
        try {
            return reinitializeEngine(engine);
        } catch (RuntimeException e) {
            log.error(e.toString(), e);
            return false;
        }
    }

    public boolean reloadInitialData(Rete engine) {
        return refreshInitialData() && resetFacts(engine);
    }

    @Override
    public boolean withNewClasses(BooleanSupplier load) {
        URLClassLoader old;
        synchronized (this) {
            old = this.classloader;
            this.classloader = null;
        }
        // the data that was read is of the old classes
        forgetInitialData();
        if (load.getAsBoolean()) {
            // the old loader is not closed: engines that are checked out still use it
            return true;
        }
        synchronized (this) {
            this.classloader = old;
        }
        forgetInitialData();
        return false;
    }

    private List<InitialData> initialData() {
        List<InitialData> all = new ArrayList<>();
        all.addAll(orEmpty(this.objectData));
        all.addAll(orEmpty(this.clipsData));
        return all;
    }

    @Override
    public boolean refreshInitialData() {
        if (this.classloader == null) {
            return true; // nothing is loaded yet
        }
        boolean ok = true;
        for (InitialData data : initialData()) {
            ok &= data.refresh();
        }
        return ok;
    }

    @Override
    public void forgetInitialData() {
        for (InitialData data : initialData()) {
            data.forget();
        }
    }

    public List<FunctionPackage> getFunctionGroups() {
        return this.functionGroups;
    }

    public List<ObjectData> getObjectData() {
        return this.objectData;
    }

    public int getInitialPool() {
        return initialPool;
    }

    public long getCheckoutTimeout() {
        return checkoutTimeout;
    }

    public void setCheckoutTimeout(long milliseconds) {
        this.checkoutTimeout = milliseconds;
    }

    public int getMaxPool() {
        return maxPool;
    }

    public int getMinPool() {
        return minPool;
    }

    public List<ObjectModel> getModels() {
        return this.models;
    }

    public String getName() {
        return this.applicationName;
    }

    public List<ClipsRuleset> getRulesets() {
        return this.rulesets;
    }

    public String getVersion() {
        return this.version;
    }

    public void setFunctionGroups(List<FunctionPackage> functionGroups) {
        this.functionGroups = functionGroups;
    }

    public void setObjectData(List<ObjectData> data) {
        this.objectData = data;
    }

    public List<ClipsInitialData> getClipsData() {
        return clipsData;
    }

    public void setClipsData(List<ClipsInitialData> clipsData) {
        this.clipsData = clipsData;
    }

    public void setInitialPool(int initial) {
        this.initialPool = initial;
    }

    public void setMaxPool(int max) {
        this.maxPool = max;
    }

    public void setMinPool(int min) {
        this.minPool = min;
    }

    public void setModels(List<ObjectModel> models) {
        this.models = models;
    }

    public void setName(String name) {
        this.applicationName = name;
    }

    public void setRulesets(List<ClipsRuleset> rulesets) {
        this.rulesets = rulesets;
    }

    public void setVersion(String value) {
        this.version = value;
    }

    public static void saveConfiguration(String filename, RuleApplication app) {
        try (FileWriter writer = new FileWriter(filename)) {
            mapper.writeValue(writer, app);
        } catch (IOException e) {
            Logger log = LogManager.getLogger(RuleServiceApplication.class);
            log.fatal(e.toString(), e);
        }
    }

    public static RuleApplication loadConfiguration(String url) {
        // the implementation class: Jackson cannot instantiate the interface
        try (FileReader reader = new FileReader(url)) {
            RuleApplication app = mapper.readValue(reader, RuleServiceApplication.class);
            return app;
        } catch (Exception e) {
            Logger log = LogManager.getLogger(RuleServiceApplication.class);
            log.fatal(e.toString(), e);
        }
        return null;
    }

    public int getCurrentPoolCount() {
        return currentPoolCount;
    }

    public void setCurrentPoolCount(int currentPoolCount) {
        this.currentPoolCount = currentPoolCount;
    }
}
