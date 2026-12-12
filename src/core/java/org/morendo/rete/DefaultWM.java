/*
 * Copyright 2002-2010 Jamocha
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://jamocha.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.rete;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.RetractException;
import org.morendo.rete.query.QueryCubeQueryJoin;
import org.morendo.rete.query.QueryHashedEqJoin;
import org.morendo.rete.query.QueryHashedEqNot;
import org.morendo.rete.query.QueryHashedNeqJoin;
import org.morendo.rete.query.QueryHashedNeqNot;
import org.morendo.rete.strategies.Strategies;

import java.lang.reflect.InvocationTargetException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Stack;

/**
 * @author Peter Lin
 *     <p>This a new implementation of the working memory that is a clean rewrite to make it
 *     organized. The old one was getting a bit messy and refactoring it was becoming a pain.
 */
public class DefaultWM implements WorkingMemory {

    private static final Logger log = LogManager.getLogger(DefaultWM.class);

    /** */
    protected Rete engine = null;

    protected RootNode root = null;

    protected Map<Object, Object> alphaMemories = null;
    protected Map<Object, Object> betaLeftMemories = null;
    protected Map<Object, Object> betaRightMemories = null;
    protected Map<Object, Object> terminalMemories = null;
    protected Map<Object, Object> queryLeftMemories = null;
    protected Map<Object, Object> queryRightMemories = null;
    protected RuleCompiler compiler = null;

    /**
     * We keep a map between the object instance and the corresponding shadown fact. If an object is
     * added as static, it is added to this map. When the rule engine is notified of changes, it
     * will check this list. If the object instance is in this list, we ignore it.
     */
    protected Map<Object, Object> staticFacts = null;

    /** We keep a map of the dynamic object instances. When the rule engine is notified */
    protected Map<Object, Object> dynamicFacts = null;

    /**
     * We use a HashMap to make it easy to determine if an existing deffact already exists in the
     * working memory. this is only used for deffacts and not for objects
     */
    protected Map<Object, Object> deffactMap = null;

    /**
     * The facts of {@link #deffactMap} by fact id, kept by assertFact and retractFact, so that a
     * fact is found by its id without a search of every fact.
     */
    private final Map<Long, Fact> factsById = new HashMap<>();

    /** Container for Defglobals */
    protected DefglobalMap defglobals = null;

    /** The initial facts the rule engine needs at startup */
    protected ArrayList<Fact> initialFacts = new ArrayList<>();

    private Agenda agenda = null;

    /** The ArrayList for the modules. */
    protected Map<Object, Module> modules = null;

    protected Map<String, Cube> cubes = null;
    protected HashMap<Object, Object> contexts = new HashMap<>();
    protected ArrayList<Module> focusStack = new ArrayList<>();
    private Module main = null;
    private Module currentModule = null;
    private Strategy theStrat = null;
    private Stack<Scope> scopes = new Stack<>();

    private boolean watchFact = false;
    private boolean watchRules = false;
    private boolean profileFire = false;
    private boolean profileAssert = false;
    private boolean profileRetract = false;

    @SuppressWarnings("this-escape") // the compiler needs its working memory from the start
    public DefaultWM(Rete engine, RootNode node, RuleCompiler compiler) {
        this.engine = engine;
        alphaMemories = engine.newMap();
        betaLeftMemories = engine.newMap();
        betaRightMemories = engine.newMap();
        terminalMemories = engine.newMap();
        // keyed by object identity (a bean's hashCode may change with its properties)
        staticFacts = new IdentityLinkedMap<>();
        dynamicFacts = new IdentityLinkedMap<>();
        deffactMap = engine.newLocalMap();
        modules = engine.newLocalMap();
        cubes = engine.newLocalMap();
        queryRightMemories = engine.newLocalMap();
        queryLeftMemories = engine.newLocalMap();
        this.defglobals = new DefglobalMap(engine);
        this.root = node;
        this.compiler = compiler;
        this.compiler.setWorkingMemory(this);
        this.agenda = new Agenda(engine);
        init();
    }

    protected void init() {
        this.theStrat = Strategies.DEPTH;
        this.main = new Defmodule(Constants.MAIN_MODULE, engine);
        this.main.setStrategy(this.theStrat);
        this.addModule(this.main);
        this.currentModule = main;
    }

    public Module addModule(String name) {
        Module mod = findModule(name);
        if (mod == null) {
            mod = new Defmodule(name, engine);
            // a new module orders its agenda the way the engine currently does
            mod.setStrategy(this.theStrat);
            this.modules.put(mod.getModuleName(), mod);
        }
        return mod;
    }

    public void addModule(Module mod) {
        if (mod != null) {
            this.modules.put(mod.getModuleName(), mod);
            this.setCurrentModule(mod);
        }
    }

    public Collection<Module> getModules() {
        return this.modules.values();
    }

    public void addCube(Cube cube) {
        if (!cubes.containsKey(cube.getName())) {
            cubes.put(cube.getName(), cube);
        }
    }

    public Cube getCube(String name) {
        return cubes.get(name);
    }

    public Cube removeCube(String name) {
        return cubes.remove(name);
    }

    public List<String> getCubes() {
        return new ArrayList<>(this.cubes.keySet());
    }

    public void assertFact(Fact fact) throws AssertException {
        if (fact instanceof Deffact d) {
            d.checkSlotTypes();
        }
        Fact f = fact;
        if (!this.containsFact(f)) {
            this.deffactMap.put(fact.equalityIndex(), f);
            f.setFactId(engine);
            this.factsById.put(f.getFactId(), f);
            // watched whether or not profiled (profiling silenced the watch)
            if (this.watchFact) {
                engine.writeMessage("==> " + fact.toFactString() + Constants.LINEBREAK, "t");
            }
            engine.beginChange();
            try {
                if (this.profileAssert) {
                    this.assertFactWProfile(f);
                } else {
                    this.root.assertObject(f, engine, this);
                }
                engine.fireEngineEvent(
                        new EngineEvent(this, EngineEvent.Kind.ASSERT, null, new Fact[] {f}));
                engine.flushPendingRetracts();
            } finally {
                engine.endChange();
            }
        } else {
            Fact existing = (Fact) this.deffactMap.get(fact.equalityIndex());
            f.resetID(existing);
            if (existing != fact && hasNewWindow(existing, fact)) {
                // the same fact for another time: it takes the place of the old one, as after a
                // modify (it was ignored, and the fact expired at its first time)
                try {
                    engine.modifyFact(existing, fact);
                } catch (RetractException e) {
                    throw new AssertException(e.getMessage());
                }
            }
        }
    }

    /**
     * Whether a fact equal to one already there changes when it holds: another window (or source,
     * service type or validity), or no limit where there was one. A fact without a window holds
     * already whenever a temporal one would.
     */
    private static boolean hasNewWindow(Fact existing, Fact fact) {
        if (!(existing instanceof TemporalFact old)) {
            return false;
        }
        return !(fact instanceof TemporalFact now)
                || now.getEffectiveTime() != old.getEffectiveTime()
                || now.getExpirationTime() != old.getExpirationTime()
                || now.getValidity() != old.getValidity()
                || !Objects.equals(now.getSource(), old.getSource())
                || !Objects.equals(now.getServiceType(), old.getServiceType());
    }

    public void assertFact(TemporalFact fact, Instant effectiveTime, Instant expirationTime)
            throws AssertException {
        if (expirationTime != null) {
            fact.setEffectiveTime(effectiveTime.toEpochMilli());
            fact.setExpirationTime(expirationTime.toEpochMilli());
        }
        assertFact(fact);
    }

    /**
     * The current implementation of assertObject is simple, but flexible. This version is not
     * multi-threaded and doesn't use an event queue. Later on a multi-threaded version will be
     * written which overrides the base implementation. If the user passes a specific template name,
     * the engine will attempt to only propogate the fact down that template. if no template name is
     * given, the engine will propogate the fact down all input nodes, including parent templates.
     *
     * @param data
     * @param template
     * @param statc
     * @param shadow
     * @throws AssertException
     */
    public void assertObject(Object data, String template, boolean statc, boolean shadow)
            throws AssertException {
        if (data == null) {
            throw new IllegalArgumentException("no object to assert");
        }
        if (this.getStaticFacts().containsKey(data) || this.getDynamicFacts().containsKey(data)) {
            // asserting the same object again does nothing (a static one used to be asserted a
            // second time as a dynamic copy)
            return;
        }
        Defclass dc = null;
        if (template == null) {
            dc = this.engine.findDefclass(data);
            // Note: cubes aren't mapped by defclass, so we always lookup by template using cube
            // name
            if (data instanceof Cube cubeValue) {
                dc = this.engine.findDefclassByTemplate((cubeValue).getName());
            }
        } else {
            dc = this.engine.findDefclassByTemplate(template);
        }
        if (dc == null) {
            // the class must be declared (definstance answered TRUE and asserted nothing)
            throw new AssertException(
                    "no defclass for " + (template != null ? template : data.getClass().getName()));
        }
        if (dc != null) {
            if (statc && !this.getStaticFacts().containsKey(data)) {
                Fact shadowfact = createFact(data, dc, template, engine.nextFactId(), false);
                // add it to the static fact map
                this.getStaticFacts().put(data, shadowfact);
                this.assertFact(shadowfact);
            } else if (!this.getDynamicFacts().containsKey(data)) {
                if (shadow) {
                    // first add the rule engine as a listener
                    if (dc.isJavaBean()) {
                        try {
                            dc.getAddListenerMethod().invoke(data, new Object[] {this.engine});
                        } catch (InvocationTargetException e) {
                            e.printStackTrace();
                        } catch (IllegalAccessException e) {
                            e.printStackTrace();
                        }
                    }
                    // second, lookup the deftemplate and create the
                    // shadow fact
                    Fact shadowfact = createFact(data, dc, template, engine.nextFactId(), false);
                    // add it to the dynamic fact map
                    this.getDynamicFacts().put(data, shadowfact);
                    this.assertFact(shadowfact);
                } else {
                    Fact nsfact = createNSFact(data, dc, engine.nextFactId());
                    this.getDynamicFacts().put(data, nsfact);
                    this.assertFact(nsfact);
                }
            }
        }
    }

    /** Method is used to assert temporal facts, which have effective and expiration time */
    public void assertTemporalObject(
            Object data, String template, Instant effective, Instant expiration, boolean statc)
            throws AssertException {
        if (data == null) {
            throw new IllegalArgumentException("no object to assert");
        }
        if (this.getStaticFacts().containsKey(data) || this.getDynamicFacts().containsKey(data)) {
            return;
        }
        Defclass dc =
                template == null
                        ? this.engine.findDefclass(data)
                        : this.engine.findDefclassByTemplate(template);
        if (dc == null) {
            // as in assertObject (nothing was asserted and nothing said)
            throw new AssertException(
                    "no defclass for " + (template != null ? template : data.getClass().getName()));
        }
        // the window first: a static object's fact had none
        TemporalFact shadowfact =
                (TemporalFact) createFact(data, dc, template, engine.nextFactId(), true);
        shadowfact.setEffectiveTime(effective.toEpochMilli());
        shadowfact.setExpirationTime(expiration.toEpochMilli());
        if (statc) {
            this.getStaticFacts().put(data, shadowfact);
        } else {
            // the engine listens to an object that is not static
            if (dc.isJavaBean()) {
                try {
                    dc.getAddListenerMethod().invoke(data, new Object[] {this.engine});
                } catch (InvocationTargetException | IllegalAccessException e) {
                    log.warn("no listener on " + data.getClass().getName(), e);
                }
            }
            this.getDynamicFacts().put(data, shadowfact);
        }
        this.assertFact(shadowfact);
    }

    /**
     * By default assertObjects will assert with shadow and dynamic. It also assumes the classes
     * aren't using an user defined template name.
     *
     * @param objs
     * @throws AssertException
     */
    public void assertObjects(List<?> objs) throws AssertException {
        engine.beginChange();
        try {
            for (Object fact : objs) {
                assertObject(fact, null, false, true);
            }
        } finally {
            engine.endChange();
        }
    }

    public void clear() {
        Iterator<?> amitr = this.alphaMemories.values().iterator();
        while (amitr.hasNext()) {
            AlphaMemory am = (AlphaMemory) amitr.next();
            am.clear();
        }
        this.alphaMemories.clear();
        // aggressivley clear the memories
        for (Object bval : this.betaLeftMemories.values()) {
            if (bval instanceof Map) {
                Map<?, ?> lmem = (Map<?, ?>) bval;
                // now iterate over the betamemories
                for (Object value : lmem.keySet()) {
                    if (value instanceof Index indx) {
                        indx.clear();
                    } else if (value instanceof Map) {
                        ((Map<?, ?>) value).clear();
                    }
                }
                lmem.clear();
            }
        }
        this.betaLeftMemories.clear();
        for (Object val : this.betaRightMemories.values()) {
            if (val instanceof HashedAlphaMemoryImpl hashedAlphaMemoryImpl) {
                (hashedAlphaMemoryImpl).clear();
            } else if (val instanceof TemporalHashedAlphaMem temporalHashedAlphaMem) {
                (temporalHashedAlphaMem).clear();
            } else if (val instanceof CubeHashMemoryImpl cubeHashMemoryImpl) {
                (cubeHashMemoryImpl).clear();
            } else {
                Map<?, ?> mem = (Map<?, ?>) val;
                mem.clear();
            }
        }
        this.betaRightMemories.clear();
        this.terminalMemories.clear();
        // the queries' memories too (they were kept)
        this.queryLeftMemories.clear();
        this.queryRightMemories.clear();
        this.root.clear();
        this.focusStack.clear();
        this.contexts.clear();
        this.agenda.clear();
        this.main.clear();
        Collection<?> mods = this.modules.values();
        Iterator<?> mitr = mods.iterator();
        while (mitr.hasNext()) {
            ((Module) mitr.next()).clear();
        }
        this.cubes.clear();
        // (clear) and close(): every fact goes
        this.deffactMap.clear();
        this.factsById.clear();
        this.addModule(this.main);
    }

    /**
     * clear the deffacts from the working memory. This does not include facts asserted using
     * assertObject.
     */
    public void clearFacts() {
        // every plain fact but the initial fact; the facts of objects stay (they are the
        // objects' to retract), and a fact that is not a Deffact (a cube's) no longer throws
        try {
            for (Object value : new ArrayList<>(this.deffactMap.values())) {
                if (value instanceof Fact f
                        && !(f.getDeftemplate() instanceof InitialFact)
                        && f.getObjectInstance() == null) {
                    this.retractFact(f);
                }
            }
        } catch (RetractException e) {
            log.debug(e.toString(), e);
        }
    }

    /**
     * Retracts the objects. The cubes stay, as definitions whose rows follow the facts (their facts
     * went too, and no cubequery matched any more).
     */
    public synchronized void clearObjects() {
        if (this.getDynamicFacts().size() > 0) {
            try {
                ArrayList<?> objects = new ArrayList<>(this.dynamicFacts.keySet());
                Iterator<?> itr = objects.iterator();
                while (itr.hasNext()) {
                    Object obj = itr.next();
                    if (!(obj instanceof Cube)) {
                        retractObject(obj);
                    }
                }
            } catch (RetractException e) {
                // log.debug(e);
            }
        }
        if (this.getStaticFacts().size() > 0) {
            try {
                ArrayList<?> objects = new ArrayList<>(this.getStaticFacts().keySet());
                Iterator<?> itr = objects.iterator();
                while (itr.hasNext()) {
                    Object obj = itr.next();
                    if (!(obj instanceof Cube)) {
                        retractObject(obj);
                    }
                }
            } catch (RetractException e) {
                // log.debug(e);
            }
        }
    }

    /**
     * The implementation will look in the current module in focus. If it isn't found, it will
     * search the other modules. The last module it checks should be the main module.
     *
     * @param data
     * @param id
     * @return
     */
    protected Fact createFact(
            Object data, Defclass dclass, String template, long id, boolean temporal)
            throws AssertException {
        Fact ft = null;
        Template dft = null;
        // any module's template, as rules find it (only the focus module's was found by name)
        if (template != null) {
            dft = engine.findTemplate(template);
        } else if (data instanceof Cube cube) {
            dft = engine.findTemplate(cube.getName());
        } else {
            dft = engine.findTemplate(dclass.getClassObject().getName());
        }
        // if the deftemplate is null, check the other modules
        if (dft == null) {
            // get the entry set from the agenda and iterate
            Iterator<?> itr = this.modules.values().iterator();
            while (itr.hasNext()) {
                Module mod = (Module) itr.next();
                if (mod.containsTemplate(dclass)) {
                    dft = mod.getTemplate(dclass);
                    break;
                }
            }
            // we've searched every module, so now check main
            if (dft == null && this.main.containsTemplate(dclass)) {
                dft = this.main.getTemplate(dclass);
            }
            if (dft == null) {
                // throw an exception
                throw new AssertException("Could not find the template");
            }
        }
        if (temporal) {
            ft = dft.createTemporalFact(data, dclass, id);
        } else {
            ft = dft.createFact(data, dclass, id);
        }
        return ft;
    }

    /**
     * convienance method for creating a Non-Shadow fact.
     *
     * @param data
     * @param id
     * @return
     */
    /** The engine stops listening to the object's property changes, if it is a bean. */
    /** The engine stops listening to an object; called while its fact is still there. */
    private void removeListener(Object data) {
        Defclass dc = this.engine.defclassOf(data);
        if (dc != null && dc.isJavaBean() && dc.getRemoveListenerMethod() != null) {
            try {
                dc.getRemoveListenerMethod().invoke(data, new Object[] {this.engine});
            } catch (InvocationTargetException | IllegalAccessException e) {
                log.debug(e.toString(), e);
            }
        }
    }

    public void stopListening() {
        for (Object data : new ArrayList<>(this.getDynamicFacts().keySet())) {
            removeListener(data);
        }
    }

    protected Fact createNSFact(Object data, Defclass dclass, long id) throws AssertException {
        // the focus module's template, else any module's (it threw NullPointerException when
        // the class was declared in another module)
        Deftemplate dft = (Deftemplate) getCurrentFocus().getTemplate(dclass);
        for (Iterator<?> itr = this.modules.values().iterator(); dft == null && itr.hasNext(); ) {
            Module mod = (Module) itr.next();
            if (mod.containsTemplate(dclass)) {
                dft = (Deftemplate) mod.getTemplate(dclass);
            }
        }
        if (dft == null) {
            throw new AssertException("Could not find the template");
        }
        NSFact fact = new NSFact(dft, dclass, data, dft.getAllSlots(), id);
        return fact;
    }

    public Module findModule(String name) {
        return this.modules.get(name);
    }

    /**
     * Returns all alpha memories in a Map. The key is the alpha node and the value is the memory
     * for it
     *
     * @return
     */
    public Map<?, ?> getAllAlphaMemories() {
        return this.alphaMemories;
    }

    /**
     * The current implementation will try to find the memory for the node. If it doesn't find it,
     * it will create a new one.
     */
    @SuppressWarnings("unchecked") // the node that created the memory knows its type
    public <T> T getAlphaMemory(Object key) {
        Object m = this.alphaMemories.get(key);
        if (m == null) {
            String mname = "alphamem" + ((BaseNode) key).nodeID;
            m =
                    key instanceof MultifieldNode
                            ? new MultifieldMemory(mname, engine)
                            : new AlphaMemoryImpl(mname, engine);
            this.alphaMemories.put(key, m);
        }
        return (T) m;
    }

    /**
     * Returns all left beta memories in a Map. The key is the beta node and the value is the memory
     * for it
     *
     * @return
     */
    public Map<?, ?> getAllBetaLeftMemories() {
        return this.betaLeftMemories;
    }

    /**
     * the current implementation will try to find the memory for the node. If it doesn't find it,
     * it will create a new Left memory, which is HashMap.
     */
    @SuppressWarnings("unchecked") // the node that created the memory knows its type
    public <T> T getBetaLeftMemory(Object key) {
        Object m = this.betaLeftMemories.get(key);
        if (m == null) {
            String mname = "blmem" + ((BaseNode) key).nodeID;
            m = engine.newBetaMemoryMap(mname);
            if (key instanceof HashedEqBNode
                    || key instanceof HashedEqNJoin
                    || key instanceof HashedNotEqBNode
                    || key instanceof HashedNotEqNJoin
                    || key instanceof NotJoin
                    || key instanceof PredicateBNode
                    || key instanceof QuantifierJoin) {
                m = new JoinMemory<>((Map<Index, Object>) m, ((BaseJoin) key)::leftKey);
            }
            this.betaLeftMemories.put(key, m);
        }
        return (T) m;
    }

    @SuppressWarnings("unchecked") // the node that created the memory knows its type
    public <T> T getQueryBetaMemory(Object key) {
        Object m = this.queryLeftMemories.get(key);
        if (m == null) {
            String mname = "query" + ((BaseNode) key).nodeID;
            m = engine.newBetaMemoryMap(mname);
            this.queryLeftMemories.put(key, m);
        }
        return (T) m;
    }

    public Map<?, ?> getAllBetaRightMemories() {
        return this.betaRightMemories;
    }

    /**
     * the current implementation will try to find the memory for the node. If it doesn't find it,
     * it checks the node type and creates the appropriate AlphaMemory for the node. Since right
     * memories are hashed, it creates the appropriate type of Hashed memory.
     */
    @SuppressWarnings("unchecked") // the node that created the memory knows its type
    public <T> T getBetaRightMemory(Object key) {
        Object val = this.betaRightMemories.get(key);
        if (val != null) {
            return (T) val;
        } else {
            if (key instanceof QuantifierJoin
                    || key instanceof NotJoin
                    || key instanceof PredicateBNode) {
                // these keep the facts that entered them
                String mname = "brmem" + ((BaseNode) key).nodeID;
                JoinMemory<Fact, Fact> right =
                        new JoinMemory<>(
                                engine.newAlphaMemoryMap(mname), ((BaseJoin) key)::rightKey);
                this.betaRightMemories.put(key, right);
                return (T) right;
            } else if (key instanceof HashedEqBNode || key instanceof HashedEqNJoin) {
                String mname = "hnode" + ((BaseNode) key).nodeID;
                HashedAlphaMemoryImpl alpha = new HashedAlphaMemoryImpl(mname, engine);
                this.betaRightMemories.put(key, alpha);
                return (T) alpha;
            } else if (key instanceof HashedNotEqBNode || key instanceof HashedNotEqNJoin) {
                String mname = "hneq" + ((BaseNode) key).nodeID;
                HashedNeqAlphaMemory alpha = new HashedNeqAlphaMemory(mname, engine);
                this.betaRightMemories.put(key, alpha);
                return (T) alpha;
            } else if (key instanceof TemporalEqNode || key instanceof TemporalIntervalNode) {
                String mname = "hnode" + ((BaseNode) key).nodeID;
                TemporalHashedAlphaMem alpha = new TemporalHashedAlphaMem(mname, engine);
                this.betaRightMemories.put(key, alpha);
                return (T) alpha;
            } else if (key instanceof CubeQueryBNode) {
                String mname = "cqbnode" + ((BaseNode) key).nodeID;
                CubeHashMemoryImpl alpha = new CubeHashMemoryImpl(mname, engine);
                this.betaRightMemories.put(key, alpha);
                return (T) alpha;
            } else {
                String mname = "brmem" + ((BaseNode) key).nodeID;
                Map<?, ?> right = engine.newAlphaMemoryMap(mname);
                this.betaRightMemories.put(key, right);
                return (T) right;
            }
        }
    }

    @SuppressWarnings("unchecked") // the node that created the memory knows its type
    public <T> T getQueryRightMemory(Object key) {
        Object val = this.queryRightMemories.get(key);
        if (val != null) {
            return (T) val;
        } else {
            if (key instanceof QueryHashedEqJoin || key instanceof QueryHashedEqNot) {
                String mname = "hnode" + ((BaseNode) key).nodeID;
                HashedAlphaMemoryImpl alpha = new HashedAlphaMemoryImpl(mname, engine);
                this.queryRightMemories.put(key, alpha);
                return (T) alpha;
            } else if (key instanceof QueryHashedNeqJoin || key instanceof QueryHashedNeqNot) {
                String mname = "hneq" + ((BaseNode) key).nodeID;
                HashedNeqAlphaMemory alpha = new HashedNeqAlphaMemory(mname, engine);
                this.queryRightMemories.put(key, alpha);
                return (T) alpha;
            } else if (key instanceof QueryCubeQueryJoin) {
                String mname = "cqbnode" + ((BaseNode) key).nodeID;
                CubeHashMemoryImpl alpha = new CubeHashMemoryImpl(mname, engine);
                this.queryRightMemories.put(key, alpha);
                return (T) alpha;
            } else {
                String mname = "brmem" + ((BaseNode) key).nodeID;
                Map<?, ?> right = engine.newAlphaMemoryMap(mname);
                this.queryRightMemories.put(key, right);
                return (T) right;
            }
        }
    }

    public Agenda getAgenda() {
        return this.agenda;
    }

    public Object getBinding(String name) {
        if (!this.scopes.isEmpty() && !name.startsWith("*")) {
            Object val = this.scopes.peek().getBindingValue(name);
            return val;
        } else {
            return this.getDefglobals().getValue(name);
        }
    }

    public boolean isRebound(String name) {
        return !this.scopes.isEmpty() && this.scopes.peek().isRebound(name);
    }

    public Object boundValue(String name) {
        Object val = getBinding(name);
        if (val == null && !isBound(name)) {
            throw new IllegalArgumentException("variable ?" + name + " is unbound");
        }
        return val;
    }

    public boolean isBound(String name) {
        return this.scopes.isEmpty() || name.startsWith("*")
                ? getDefglobals().isDefined(name)
                : this.scopes.peek().isBound(name);
    }

    public Map<Object, Object> getDeffactMap() {
        return this.deffactMap;
    }

    public DefglobalMap getDefglobals() {
        return this.defglobals;
    }

    public List<Fact> getAllFacts() {
        ArrayList<Fact> facts = new ArrayList<>();
        facts.addAll(this.getDeffacts());
        return facts;
    }

    public List<Fact> getDeffacts() {
        ArrayList<Fact> objects = new ArrayList<>();
        Iterator<Object> itr = this.getDeffactMap().values().iterator();
        while (itr.hasNext()) {
            Object fact = itr.next();
            objects.add((Fact) fact);
        }
        return objects;
    }

    public Fact getFactById(long id) {
        Fact indexed = this.factsById.get(id);
        if (indexed != null) {
            return indexed;
        }
        // an object whose fact equals one already there is in these maps only
        for (Object fact : this.getDynamicFacts().values()) {
            if (((Fact) fact).getFactId() == id) {
                return (Fact) fact;
            }
        }
        for (Object fact : this.getStaticFacts().values()) {
            if (((Fact) fact).getFactId() == id) {
                return (Fact) fact;
            }
        }
        return null;
    }

    public List<Object> getObjects() {
        ArrayList<Object> objects = new ArrayList<>();
        Iterator<?> itr = this.getDynamicFacts().keySet().iterator();
        while (itr.hasNext()) {
            Object key = itr.next();
            if (!(key instanceof Fact)) {
                objects.add(key);
            }
        }
        itr = this.getStaticFacts().keySet().iterator();
        while (itr.hasNext()) {
            Object key = itr.next();
            if (!(key instanceof Fact)) {
                objects.add(key);
            }
        }
        return objects;
    }

    public List<Fact> getInitialFacts() {
        return this.initialFacts;
    }

    public Module getCurrentFocus() {
        return this.currentModule;
    }

    public Module getMain() {
        return this.main;
    }

    public Map<Object, Object> getDynamicFacts() {
        return this.dynamicFacts;
    }

    public RuleCompiler getRuleCompiler() {
        return this.compiler;
    }

    public Map<Object, Object> getStaticFacts() {
        return this.staticFacts;
    }

    public Strategy getStrategy() {
        return this.theStrat;
    }

    @SuppressWarnings("unchecked")
    public Map<Index, Activation> getTerminalMemory(Object key) {
        Object m = this.terminalMemories.get(key);
        if (m == null) {
            m = engine.newTerminalMap();
            this.terminalMemories.put(key, m);
        }
        return (Map<Index, Activation>) m;
    }

    /**
     * Modify will call retract with the old fact, followed by updating the fact instance and
     * asserting the fact.
     *
     * @param data
     */
    public void modifyObject(Object data) throws AssertException, RetractException {
        // a static object is refreshed too, when asked (it just isn't listened to)
        Map<Object, Object> objects =
                this.getDynamicFacts().containsKey(data)
                        ? this.getDynamicFacts()
                        : this.getStaticFacts().containsKey(data) ? this.getStaticFacts() : null;
        if (objects != null) {
            // not by the object's class: one asserted under its superclass's template has no
            // defclass of its own, and its fact was lost
            Defclass dc = this.engine.defclassOf(data);
            // first we retract the fact
            Fact ft = (Fact) objects.remove(data);
            // check to see if the fact is a temporal fact
            boolean temporal = false;
            if (ft instanceof TemporalFact) {
                temporal = true;
            }
            long fid = ft.getFactId();
            engine.beginChange();
            try {
                this.retractFact(ft);
                // create a new fact with the same ID, in the same time window
                Fact old = ft;
                // and of the same template, whichever module is in focus: a cube's was looked up by
                // name in the focus module, and the cube lost its fact when another module was
                Template templ = old.getDeftemplate();
                if (old instanceof NSFact) {
                    // without a shadow copy still (it got one)
                    Deftemplate dft = (Deftemplate) templ;
                    ft = new NSFact(dft, dc, data, dft.getAllSlots(), fid);
                } else {
                    ft =
                            temporal
                                    ? templ.createTemporalFact(data, dc, fid)
                                    : templ.createFact(data, dc, fid);
                }
                if (old instanceof TemporalFact o && ft instanceof TemporalFact n) {
                    n.setEffectiveTime(o.getEffectiveTime());
                    n.setExpirationTime(o.getExpirationTime());
                }
                objects.put(data, ft);
                this.assertFact(ft);
            } finally {
                engine.endChange();
            }
        }
    }

    public boolean profileAssert() {
        return this.profileAssert;
    }

    public boolean profileFire() {
        return this.profileFire;
    }

    public boolean profileRetract() {
        return this.profileRetract;
    }

    public boolean watchFact() {
        return this.watchFact;
    }

    public boolean watchRules() {
        return this.watchRules;
    }

    public void popScope() {
        this.scopes.pop();
    }

    public void pushScope(Scope s) {
        this.scopes.push(s);
    }

    public void removeAlphaMemory(Object key) {
        this.alphaMemories.remove(key);
    }

    public void removeNodeMemories(Object node) {
        this.alphaMemories.remove(node);
        this.betaLeftMemories.remove(node);
        this.betaRightMemories.remove(node);
        // a removed rule's terminal memory too: it kept the fired matches, and their facts,
        // until (clear)
        this.terminalMemories.remove(node);
    }

    public Module removeModule(String name) {
        return this.modules.remove(name);
    }

    public void retractFact(Fact fact) throws RetractException {
        // only the fact working memory holds: a fact kept by value (in a global, passed to a
        // deffunction) after its retract took an equal fact asserted since out of the map, and
        // its retract went through the network again
        if (this.deffactMap.get(fact.equalityIndex()) != fact) {
            return;
        }
        this.deffactMap.remove(fact.equalityIndex());
        this.factsById.remove(fact.getFactId(), fact);
        if (watchFact) {
            engine.writeMessage("<== " + fact.toFactString() + Constants.LINEBREAK, "t");
        }
        engine.beginChange();
        try {
            if (this.profileRetract) {
                this.retractFactWProfile(fact);
            } else {
                this.root.retractObject(fact, engine, this);
            }
            engine.fireEngineEvent(
                    new EngineEvent(this, EngineEvent.Kind.RETRACT, null, new Fact[] {fact}));
            // a no-agenda rule the retract made true fires now, as after an assert (it used to
            // wait for the next assert or fire)
            engine.flushPendingRetracts();
        } finally {
            engine.endChange();
        }
    }

    /**
     * @param data
     */
    public synchronized void retractObject(Object data) throws RetractException {
        if (this.getStaticFacts().containsKey(data)) {
            Fact ft = (Fact) this.getStaticFacts().remove(data);
            this.retractFact(ft);
            // Note: not sure if this could potentially lead to a slow memory
            // leak under load if we don't clear the shadow fact for an object
            if (ft.getObjectInstance() == null) {
                ft.clear();
            }
        } else if (this.getDynamicFacts().containsKey(data)) {
            // the engine stops listening, or a later assert of the object hears every change
            // twice
            removeListener(data);
            Fact ft = (Fact) this.getDynamicFacts().remove(data);
            this.retractFact(ft);
            // Note: not sure if this could potentially lead to a slow memory
            // leak under load if we don't clear the shadow fact for an object
            if (ft.getObjectInstance() == null) {
                ft.clear();
            }
        }
    }

    public void setBindingValue(String key, Object value) {
        if (!this.scopes.isEmpty() && !key.startsWith("*")) {
            this.scopes.peek().setBindingValue(key, value);
        } else {
            getDefglobals().declareDefglobal(key, value);
        }
    }

    public Object unbind(String key) {
        if (!this.scopes.isEmpty() && !key.startsWith("*")) {
            this.scopes.peek().unbind(key);
            return null;
        }
        return getDefglobals().resetValue(key);
    }

    public void setCurrentModule(Module mod) {
        this.currentModule = mod;
    }

    public void pushFocus(Module mod) {
        if (mod != null && mod != this.currentModule) {
            this.focusStack.add(this.currentModule);
            this.currentModule = mod;
        }
    }

    public void clearQueryMemories(java.util.Collection<?> nodes) {
        // query alpha nodes keep no memory; only the joins do, in the two query maps
        for (Object node : nodes) {
            this.queryLeftMemories.remove(node);
            this.queryRightMemories.remove(node);
        }
    }

    public void resetFocus() {
        this.focusStack.clear();
        this.currentModule = this.main;
    }

    public List<Module> getFocusStack() {
        List<Module> stack = new ArrayList<>();
        stack.add(this.currentModule);
        for (int idx = this.focusStack.size() - 1; idx >= 0; idx--) {
            stack.add(this.focusStack.get(idx));
        }
        return stack;
    }

    public boolean popFocus() {
        if (this.focusStack.isEmpty()) {
            return false;
        }
        this.currentModule = this.focusStack.remove(this.focusStack.size() - 1);
        return true;
    }

    public void removeFocus(Module mod) {
        if (mod == this.currentModule) {
            popFocus();
        } else {
            int last = this.focusStack.lastIndexOf(mod);
            if (last >= 0) {
                this.focusStack.remove(last);
            }
        }
    }

    public void setProfileAssert(boolean profileAssert) {
        this.profileAssert = profileAssert;
    }

    public void setProfileFire(boolean profileFire) {
        this.profileFire = profileFire;
    }

    public void setProfileRetract(boolean profileRetract) {
        this.profileRetract = profileRetract;
    }

    /**
     * Sets the strategy of every module: the engine has one, as in CLIPS (it used to change the
     * module in focus only); a module defined later takes it as well.
     */
    public void setStrategy(Strategy strategy) {
        this.theStrat = strategy;
        for (Module mod : this.modules.values()) {
            mod.setStrategy(strategy);
        }
    }

    public void setWatchFact(boolean watchFact) {
        this.watchFact = watchFact;
    }

    public void setWatchRules(boolean watchRules) {
        this.watchRules = watchRules;
    }

    /// ----- helper methods that are not defined in WorkingMemory interface ----- ///

    protected void assertFactWProfile(Fact fact) throws AssertException {
        engine.getProfileStats().startAssert();
        this.root.assertObject(fact, engine, this);
        engine.getProfileStats().endAssert();
    }

    public boolean containsFact(Fact fact) {
        return this.deffactMap.containsKey(fact.equalityIndex());
    }

    /**
     * @param fact
     * @throws RetractException
     */
    protected void retractFactWProfile(Fact fact) throws RetractException {
        engine.getProfileStats().startRetract();
        this.root.retractObject(fact, engine, this);
        engine.getProfileStats().endRetract();
    }
}
