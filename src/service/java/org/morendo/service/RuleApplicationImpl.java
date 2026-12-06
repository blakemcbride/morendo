package org.morendo.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.ServletContext;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.morendo.rete.Function;
import org.morendo.rete.Rete;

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
public class RuleApplicationImpl implements RuleApplication {

    @JsonIgnore private transient Logger log = LogManager.getLogger(RuleApplicationImpl.class);
    private String applicationName = null;
    private String version = null;
    private List<ObjectModel> models = null;
    private List<ObjectData> objectData = null;
    private List<JSONData<?>> jsonData = null;
    private List<ClipsInitialData> clipsData = null;
    private List<FunctionPackage> functionGroups = null;
    private List<ClipsRuleset> rulesets = new ArrayList<>();

    /**
     * FunctionGroup just lists the names; the instances each engine was given, to take them out of
     * it when they are loaded again.
     */
    @JsonIgnore
    private final Map<Rete, List<Object>> functionInstances =
            Collections.synchronizedMap(new WeakHashMap<>());

    private int minPool;
    private int maxPool;
    private long checkoutTimeout = 5000;
    private int initialPool;
    @JsonIgnore private int currentPoolCount;
    @JsonIgnore private URLClassLoader classloader = null;
    @JsonIgnore private static ObjectMapper mapper = new ObjectMapper();
    private ServletContext servletCtx = null;

    public RuleApplicationImpl() {
        super();
    }

    public void readBean(RuleApplicationBean bean) {
        this.maxPool = bean.getMaxPool();
        this.minPool = bean.getMinPool();
        this.checkoutTimeout = bean.getCheckoutTimeout();
        this.applicationName = bean.getName();
        this.version = bean.getVersion();
        this.functionGroups = bean.getFunctionGroups();
        this.initialPool = bean.getInitialPool();
        this.clipsData = bean.getClipsData();
        this.objectData = bean.getObjectData();
        this.jsonData = bean.getJsonData();
        this.models = bean.getModels();
        this.rulesets = bean.getRulesets();
    }

    /** A list the configuration left out is empty (a missing "models" threw NPE). */
    private static <T> List<T> orEmpty(List<T> list) {
        return list != null ? list : new ArrayList<>();
    }

    /**
     * Releases what the application built for its engines: the class loader and the function
     * instances. The configuration stays (clearing it emptied the lists the configuration beans
     * share, so engines made after a reinitialize had no rules or data).
     */
    @JsonIgnore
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

    @JsonIgnore
    public void setServletContext(ServletContext ctx) {
        this.servletCtx = ctx;
    }

    /**
     * Creates a new URLClassLoader using the URL's from the models, and functions. The initial data
     * depends on the model definitions and should not use any data that isn't declared in the
     * models.
     *
     * @return
     */
    @JsonIgnore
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
        for (JSONData<?> json : orEmpty(this.jsonData)) {
            json.setRuleApplication(this);
        }
        if (this.functionGroups != null) {
            for (int idx = 0; idx < functionGroups.size(); idx++) {
                org.morendo.service.FunctionPackage functionGroup = functionGroups.get(idx);
                if (functionGroup.getURLObject() != null) {
                    urls.add(functionGroup.getURLObject());
                }
            }
        }
        // the parent is the loader Morendo is in, the web application's in a container. The system
        // class loader has no Morendo there, and a function package needs its Function
        return URLClassLoader.newInstance(
                urls.toArray(new URL[0]), this.getClass().getClassLoader());
    }

    @JsonIgnore
    public ClassLoader getClassLoaders() {
        return this.classloader;
    }

    @JsonIgnore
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
    @JsonIgnore
    public synchronized boolean initializeEngine(Rete engine) {
        // one class loader for the application, shared by its engines (one per engine meant an
        // object matched only the newest engine's classes, and the loaders were never closed)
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
                                + this.applicationName
                                + " "
                                + this.version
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
    @JsonIgnore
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
    @JsonIgnore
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
                    log.info("load function group: " + clzz.getName());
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

    @JsonIgnore
    public boolean loadRulesets(Rete engine) {
        boolean success = true;
        this.rulesets = orEmpty(this.rulesets);
        for (int idx = 0; idx < this.rulesets.size(); idx++) {
            Ruleset ruleset = this.rulesets.get(idx);
            success = ruleset.loadRuleset(engine);
            if (!success) {
                break;
            }
        }
        return success;
    }

    @JsonIgnore
    public boolean loadInitialData(Rete engine) {
        boolean success = true;
        this.objectData = orEmpty(this.objectData);
        this.clipsData = orEmpty(this.clipsData);
        this.jsonData = orEmpty(this.jsonData);
        for (int idx = 0; idx < this.objectData.size(); idx++) {
            InitialData initialData = this.objectData.get(idx);
            success &= initialData.loadData(engine);
        }
        for (int idx = 0; idx < this.clipsData.size(); idx++) {
            ClipsInitialData initialData = this.clipsData.get(idx);
            success &= initialData.loadData(engine);
        }
        for (int idx = 0; idx < this.jsonData.size(); idx++) {
            JSONData<?> jdata = this.jsonData.get(idx);
            jdata.setServletContext(servletCtx);
            success &= jdata.loadData(engine);
        }
        this.log.info(
                " asserted data: clips("
                        + this.clipsData.size()
                        + ") - object("
                        + this.objectData.size()
                        + ") - json("
                        + this.jsonData.size()
                        + ")");
        return success;
    }

    /**
     * Reinitialize calls close first to clear the application. Next it reloads the jar files in the
     * classloader and continues.
     */
    @JsonIgnore
    public boolean reinitializeEngine(Rete engine) {
        // the engine starts over from the configuration, which close() no longer clears (it
        // used to clear it and then answer false)
        engine.clearAll();
        return initializeEngine(engine);
    }

    /** */
    @JsonIgnore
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

    @JsonIgnore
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

    @JsonIgnore
    public boolean reloadInitialData(Rete engine) {
        return refreshInitialData() && resetFacts(engine);
    }

    @JsonIgnore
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
        all.addAll(orEmpty(this.jsonData));
        return all;
    }

    @JsonIgnore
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

    @JsonIgnore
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

    public List<ClipsInitialData> getClipsData() {
        return this.clipsData;
    }

    public List<JSONData<?>> getJsonData() {
        return this.jsonData;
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

    public void setClipsData(List<ClipsInitialData> data) {
        this.clipsData = data;
    }

    public void setJsonData(List<JSONData<?>> data) {
        this.jsonData = data;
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

    @JsonIgnore
    public static void saveConfiguration(String filename, RuleApplication app) {
        try (FileWriter writer = new FileWriter(filename)) {
            mapper.writeValue(writer, app);
        } catch (IOException e) {
            Logger log = LogManager.getLogger(RuleApplicationImpl.class);
            log.fatal(e.toString(), e);
        }
    }

    @JsonIgnore
    public static RuleApplication loadConfiguration(String url) {
        // the implementation class: Jackson cannot instantiate the interface
        try (FileReader reader = new FileReader(url)) {
            RuleApplication app = mapper.readValue(reader, RuleApplicationImpl.class);
            return app;
        } catch (Exception e) {
            Logger log = LogManager.getLogger(RuleApplicationImpl.class);
            log.fatal(e.toString(), e);
        }
        return null;
    }

    @JsonIgnore
    public int getCurrentPoolCount() {
        return currentPoolCount;
    }

    @JsonIgnore
    public void setCurrentPoolCount(int currentPoolCount) {
        this.currentPoolCount = currentPoolCount;
    }
}
