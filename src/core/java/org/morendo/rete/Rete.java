/*
 * Copyright 2002-2020 Peter Lin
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
package org.morendo.rete;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.morendo.messagerouter.MessageRouter;
import org.morendo.parser.clips.CLIPSParser;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.ExecuteException;
import org.morendo.rete.exception.FunctionException;
import org.morendo.rete.exception.RetractException;
import org.morendo.rete.exception.TemplateAssociationException;
import org.morendo.rete.functions.io.BatchFunction;
import org.morendo.rete.functions.io.BuildFunction;
import org.morendo.rete.measures.Measure;
import org.morendo.rete.measures.MeasureGroup;
import org.morendo.rete.query.QueryObjTypeNode;
import org.morendo.rete.util.FactUtils;
import org.morendo.rete.util.ProfileStats;
import org.morendo.rule.Defquery;
import org.morendo.rule.GraphQuery;
import org.morendo.rule.Query;
import org.morendo.rule.Rule;

import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.Writer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author Peter Lin
 *     <p>This is the main Rete engine class. For now it's called Rete, but I may change it to
 *     Engine to be more generic.
 */
/**
 * The rule engine: working memory, RETE network, agenda, templates and functions.
 *
 * <p>Threading: an instance is not thread-safe. All calls must come from one thread, or be
 * serialized through the MessageRouter's command thread, which is how the shell and the GUI drive
 * it.
 *
 * <p>The class is {@code @NullMarked} (jspecify): parameters and return values are non-null unless
 * annotated {@code @Nullable}, which marks the lookups that answer null for an unknown name and the
 * optional template, parent and expiration arguments.
 */
@SuppressWarnings(
        "this-escape") // the router, root node and compilers are created with a reference to the
// engine
@NullMarked
public class Rete implements PropertyChangeListener, CompilerListener {

    /** */
    /** What (watch ...) and (unwatch ...) switch on. */
    public enum Watch {
        ACTIVATIONS,
        ALL,
        FACTS,
        RULES
    }

    /** What (profile ...) and (unprofile ...) switch on. */
    public enum Profile {
        ADD_ACTIVATION,
        ASSERT,
        ALL,
        FIRE,
        RETRACT,
        RM_ACTIVATION
    }

    protected boolean halt = true;
    protected int firingcount = 0;
    protected boolean prettyPrint = false;
    protected WorkingMemory workingMem = null;
    private final TemplateRegistry templates = new TemplateRegistry(this);
    private final FunctionRegistry functionRegistry = new FunctionRegistry(this);
    private final EngineOutput output = new EngineOutput(this);

    /**
     * the key is the Class object. The value is the defclass. the defclass is then used to lookup
     * the deftemplate in the current Module.
     */

    /** this is the HashMap for all functions. This means all function names are unique. */

    /** The HashMap for all measures */

    /** an ArrayList for the listeners */
    /** Thread-safe: the GUI adds and removes listeners on the EDT while the engine runs. */
    protected java.util.List<EngineEventListener> listeners =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    private long lastFactId = 1;

    private int lastNodeId = 0;

    // private InterpretedFunction intrFunction = null; Unused
    private Logger log = null;
    private MessageRouter router = new MessageRouter(this);
    protected Deftemplate initFact = new InitialFact();
    private RootNode root = new RootNode(this);
    private RuleCompiler compiler = null;
    private Map<Rule, Object> rulesFired = new HashMap<>();
    private QueryCompiler queryCompiler = null;
    private GraphQueryCompiler graphQueryCompiler = null;
    private Map<String, Query> queries = new HashMap<>();
    private Map<String, GraphQuery> graphQueries = new HashMap<>();
    private final List<Runnable> closeHooks = new ArrayList<>();

    /** This engine's profiling counters; (profile) switches what is timed. */
    private final ProfileStats profileStats = new ProfileStats();

    private volatile boolean closed = false;

    /** */
    @SuppressWarnings("unchecked")
    public Rete() {
        super();
        log = LogManager.getLogger(Rete.class);
        this.compiler =
                new DefaultRuleCompiler(
                        this, (Map<Template, ObjectTypeNode>) this.root.getObjectTypeNodes());
        this.queryCompiler =
                new DefaultQueryCompiler(
                        this, (Map<Template, QueryObjTypeNode>) this.root.getObjectTypeNodes());
        this.graphQueryCompiler = new GraphQueryCompiler(this);
        this.workingMem = new DefaultWM(this, root, compiler);
        init();
        startLog();
    }

    @SuppressWarnings("unchecked")
    public Rete(Logger logger) {
        super();
        this.log = logger;
        this.compiler =
                new DefaultRuleCompiler(
                        this, (Map<Template, ObjectTypeNode>) this.root.getObjectTypeNodes());
        // the query compilers too (they were left null, so defquery threw)
        this.queryCompiler =
                new DefaultQueryCompiler(
                        this, (Map<Template, QueryObjTypeNode>) this.root.getObjectTypeNodes());
        this.graphQueryCompiler = new GraphQueryCompiler(this);
        this.workingMem = new DefaultWM(this, root, compiler);
        init();
        startLog();
    }

    /** initialization logic should go here */
    protected void init() {
        loadBuiltInFunctions();
        loadBuiltInMeasures();
        declareInitialFact();
        this.declareGraph();
        this.compiler.addListener(this);
    }

    protected void loadBuiltInFunctions() {
        this.functionRegistry.loadBuiltIns();
    }

    protected void loadBuiltInMeasures() {
        this.functionRegistry.loadBuiltInMeasures();
    }

    protected void clearBuiltInFunctions() {
        this.functionRegistry.clear();
    }

    protected void clearBuiltInMeasures() {
        this.functionRegistry.clearMeasures();
    }

    protected void startLog() {
        log.info("Morendo started");
    }

    protected void declareInitialFact() {
        declareTemplate(initFact);
        assertInitialFact();
    }

    /** Asserts a fresh initial fact, the one rules without a left-hand side match. */
    protected void assertInitialFact() {
        Deffact ifact = (Deffact) initFact.createFact(null, null, this.nextFactId());
        try {
            this.assertFact(ifact);
        } catch (AssertException e) {
            // an error should not occur
            log.info(e.toString(), e);
        }
    }

    protected void declareGraph() {
        this.templates.setAnnounce(false);
        try {
            this.declareObject(
                    org.morendo.model.Graph.class, org.morendo.model.Graph.class.getSimpleName());
            this.declareObject(
                    org.morendo.model.Node.class, org.morendo.model.Node.class.getSimpleName());
            this.declareObject(
                    org.morendo.model.Edge.class, org.morendo.model.Edge.class.getSimpleName());
        } finally {
            this.templates.setAnnounce(true);
        }
    }

    // ----- methods for clearing rules and facts ----- //

    /** Clear the objects from the working memory */
    public void clearObjects() {
        this.workingMem.clearObjects();
    }

    /**
     * clear the deffacts from the working memory. This does not include facts asserted using
     * assertObject.
     */
    public void clearFacts() {
        this.workingMem.clearFacts();
    }

    /** Iterates over all modules and removes all rules. */
    public synchronized void clearRules() {
        Collection<?> modules = this.workingMem.getModules();
        Iterator<?> iterator = modules.iterator();
        while (iterator.hasNext()) {
            Defmodule mod = (Defmodule) iterator.next();
            mod.removeAllRules(this, this.workingMem);
        }
    }

    /** clear all objects and deffacts */
    public void clearAll() {
        List<Rule> rules = new ArrayList<>();
        for (Module mod : this.workingMem.getModules()) {
            for (Object rule : mod.getAllRules()) {
                rules.add((Rule) rule);
            }
        }
        closeResourcesExcept(java.util.Set.of());
        this.workingMem.stopListening();
        this.workingMem.getDynamicFacts().clear();
        this.workingMem.getStaticFacts().clear();
        this.workingMem.getDeffactMap().clear();
        this.workingMem.clear();
        this.workingMem.getDefglobals().clear();

        /**
         * Clear out the modules too. Disturbing the working memory upsets the iteration, so build a
         * list of module names and then remove by name, except MAIN.
         */
        ArrayList<String> modNames = new ArrayList<>();
        Collection<Module> modules = this.workingMem.getModules();
        String modName;
        for (Module mod : modules) {
            modName = mod.getModuleName();
            if (!modName.equals(Constants.MAIN_MODULE)) {
                modNames.add(mod.getModuleName());
                mod.clear();
            }
        }
        for (String mod : modNames) workingMem.removeModule(mod);
        for (Module mod : this.workingMem.getModules()) {
            for (Deffacts dfs : new ArrayList<>(mod.getAllDeffacts())) {
                mod.removeDeffacts(dfs.getName());
            }
        }

        // now we clear all the rules and templates
        this.clearDefclass();
        this.queries.clear();
        this.graphQueries.clear();
        this.profileStats.reset();
        this.lastFactId = 1;
        this.lastNodeId = 1;
        this.clearBuiltInFunctions();
        this.loadBuiltInFunctions();
        this.clearBuiltInMeasures();
        this.loadBuiltInMeasures();
        FactUtils.reset();
        declareInitialFact();
        declareGraph();
        rules.forEach(this::ruleGone);
        // a (clear) at the head of a rule file took away the templates derived for that file
        for (String templates : this.derivedTemplates) {
            defineTemplates(templates);
        }
    }

    /**
     * How deep eval and batch may nest ({@code -Dmorendo.source.limit=<n>}, default 500). Source
     * that evaluates or loads itself without end used up the heap before the stack, which ended the
     * shell with OutOfMemoryError.
     */
    public static final int SOURCE_LIMIT = Integer.getInteger("morendo.source.limit", 500);

    private int sourceDepth = 0;

    /**
     * Called before CLIPS source is read inside a running call (eval, batch); {@link #leaveSource}
     * must follow in a finally block.
     *
     * @throws SourceNestingException at the limit
     */
    public void enterSource(String what) {
        if (this.sourceDepth >= SOURCE_LIMIT) {
            throw new SourceNestingException(
                    what + " is nested " + this.sourceDepth + " deep: endless recursion?");
        }
        this.sourceDepth++;
    }

    public void leaveSource() {
        this.sourceDepth--;
    }

    /** Templates worked out from the rules, as CLIPS text; clearAll defines them again. */
    private final List<String> derivedTemplates = new ArrayList<>();

    /**
     * Defines templates worked out from rule sources ({@link RuleBase#deriveTemplates}, the {@code
     * derive-templates} function) and keeps them: they are defined again after a {@code (clear)},
     * so a source that starts by clearing the engine still finds them. A template whose name the
     * engine has already is left out.
     *
     * @param templates deftemplate constructs as CLIPS text
     * @throws IllegalArgumentException for text that does not parse or a template not defined
     */
    public void defineDerivedTemplates(String templates) {
        if (!templates.isEmpty()) {
            defineTemplates(templates);
            this.derivedTemplates.add(templates);
        }
    }

    /** The name of a template in the text {@link TemplateUsage#deftemplates} writes, one a line. */
    static String templateName(String deftemplate) {
        String[] words = deftemplate.split("[ ()]+", 4);
        return words.length > 2 ? words[2] : "";
    }

    private void defineTemplates(String all) {
        StringBuilder missing = new StringBuilder();
        for (String line : all.split("\n")) {
            if (!line.isEmpty() && findTemplate(templateName(line)) == null) {
                missing.append(line).append('\n');
            }
        }
        String templates = missing.toString();
        if (templates.isEmpty()) {
            return;
        }
        ClipsSource.load(
                this,
                new CLIPSParser(
                        this,
                        new java.io.ByteArrayInputStream(
                                templates.getBytes(java.nio.charset.StandardCharsets.UTF_8))),
                "derived templates");
    }

    /** Tells the compiler's listeners that a rule was removed. */
    void ruleGone(Rule rule) {
        CompileEvent event = new CompileEvent(rule, CompileEvent.Kind.REMOVE_RULE);
        event.setRule(rule);
        event.setMessage("was removed");
        this.compiler.notifyListener(event);
    }

    public void clearDefclass() {
        this.templates.clear();
    }

    /**
     * Registers code to run when the engine is closed, for example to end an application when
     * (exit) is evaluated. The hooks run in the order they were added; an exception of one is
     * logged.
     */
    public void addCloseHook(Runnable hook) {
        this.closeHooks.add(hook);
    }

    /**
     * What the engine's functions hold open outside it, such as a message client's connection. It
     * is closed when the engine is cleared or closed.
     */
    private final java.util.Set<AutoCloseable> resources =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Has the resource closed when the engine is cleared or closed. */
    public void addResource(AutoCloseable resource) {
        this.resources.add(resource);
    }

    /** Forgets a resource its user has closed. */
    public void removeResource(AutoCloseable resource) {
        this.resources.remove(resource);
    }

    /** The resources open now. */
    public java.util.Set<AutoCloseable> getResources() {
        return java.util.Set.copyOf(this.resources);
    }

    /** Closes the resources opened since the given ones were the open ones. */
    public void closeResourcesExcept(java.util.Set<AutoCloseable> kept) {
        for (AutoCloseable resource : getResources()) {
            if (kept.contains(resource)) {
                continue;
            }
            this.resources.remove(resource);
            try {
                resource.close();
            } catch (Exception e) {
                // one that fails does not keep the others open
                log.warn(e.toString(), e);
            }
        }
    }

    /** True once close() has run; the shell stops reading when it sees this. */
    public boolean isClosed() {
        return this.closed;
    }

    /**
     * A closed engine has no functions left: loading into it failed with a NullPointerException.
     *
     * @throws IllegalStateException when the engine was closed
     */
    private void requireOpen() {
        if (this.closed) {
            throw new IllegalStateException("the engine is closed");
        }
    }

    /**
     * Releases the engine: clears working memory and registries, stops the router, runs the close
     * hooks.
     */
    /** The engine's condition compilers (a compiler.CompilerProvider), made on first use. */
    private @Nullable Object compilerProvider;

    public @Nullable Object getCompilerProvider() {
        return this.compilerProvider;
    }

    public void setCompilerProvider(Object provider) {
        this.compilerProvider = provider;
    }

    public void close() {
        if (this.closed) {
            // closing twice does nothing (it ran the close hooks again)
            return;
        }
        this.closed = true;
        closeResourcesExcept(java.util.Set.of());
        this.output.close(null);
        // before the objects are dropped: the classes are still declared
        this.workingMem.stopListening();
        this.workingMem.clear();
        this.templates.clear();
        this.workingMem.getDeffactMap().clear();
        this.workingMem.getDynamicFacts().clear();
        this.functionRegistry.clear();
        this.workingMem.getInitialFacts().clear();
        this.listeners.clear();
        this.workingMem.getStaticFacts().clear();
        this.router.shutdown();
        for (Runnable hook : this.closeHooks) {
            try {
                hook.run();
            } catch (RuntimeException e) {
                // the hooks after it run all the same
                log.error("a close hook failed: " + e, e);
            }
        }
    }

    protected void addRuleFired(Rule r) {
        this.rulesFired.put(r, null);
    }

    /** Set by (halt); fire() stops after the current activation and clears it. */
    private volatile boolean halted = false;

    public void halt() {
        this.halted = true;
    }

    public boolean isHalted() {
        return this.halted;
    }

    /** Delivers an engine event to every registered listener. */
    void fireEngineEvent(EngineEvent event) {
        if (!this.listeners.isEmpty()) {
            for (EngineEventListener listener : new ArrayList<>(this.listeners)) {
                listener.eventOccurred(event);
            }
        }
    }

    /** Facts found expired while an assertion was propagating; retracted once it has finished. */
    private final List<Fact> pendingRetracts = new ArrayList<>();

    void retractLater(Fact fact) {
        if (!this.pendingRetracts.contains(fact)) {
            this.pendingRetracts.add(fact);
        }
    }

    /**
     * Activations of no-agenda rules, fired once the assertion that made them has finished
     * propagating (firing during propagation changed node memories being iterated).
     */
    private final List<Activation> pendingFirings = new ArrayList<>();

    void fireAfterPropagation(Activation act) {
        this.pendingFirings.add(act);
    }

    /**
     * The match of a waiting no-agenda firing was retracted before it fired: the firing is dropped.
     * Answers whether there was one.
     */
    boolean cancelPendingFiring(TerminalNode2 node, Index inx) {
        for (java.util.Iterator<Activation> it = this.pendingFirings.iterator(); it.hasNext(); ) {
            if (it.next() instanceof LinkedActivation act
                    && act.getTerminalNode() == node
                    && act.getIndex().equals(inx)) {
                it.remove();
                return true;
            }
        }
        return false;
    }

    /** The errors met while matching, of the change being made. */
    private static final class MatchErrors {
        /** How many changes are open, one inside the other. */
        private int depth = 0;

        private @Nullable Throwable first = null;
    }

    private MatchErrors matchErrors = new MatchErrors();

    /**
     * Opens a change: an assert, a retract, or several that belong together (a modify, a reset, a
     * rule's definition). An expression that fails while facts are matched is false for that match
     * and the change goes on to its end, so that every rule sees the same facts; {@link
     * #endChange()} then throws the first error. (The error used to stop the fact half-way: rules
     * after the failing one never saw it, and a not of it still held.) Always followed by endChange
     * in a finally block.
     */
    public void beginChange() {
        this.matchErrors.depth++;
    }

    /** Closes a change; the outermost one throws the first error its matching met. */
    public void endChange() {
        MatchErrors errors = this.matchErrors;
        if (--errors.depth == 0 && errors.first != null) {
            Throwable first = errors.first;
            errors.first = null;
            if (first instanceof Error error) {
                throw error;
            }
            throw (RuntimeException) first;
        }
    }

    /**
     * Evaluates an expression of a rule's conditions: an error is kept for the end of the change
     * and the answer is then {@code onError}.
     */
    boolean matches(java.util.function.BooleanSupplier expression, boolean onError) {
        try {
            return expression.getAsBoolean();
        } catch (RuntimeException | StackOverflowError e) {
            if (this.matchErrors.depth == 0) {
                throw e;
            }
            if (this.matchErrors.first == null) {
                this.matchErrors.first = e;
            }
            return onError;
        }
    }

    /** Runs a rule's actions, whose changes are their own and not part of the one being made. */
    private void execute(Activation act) throws ExecuteException {
        MatchErrors outer = this.matchErrors;
        this.matchErrors = new MatchErrors();
        this.pushScope(act.getRule());
        try {
            this.addRuleFired(act.getRule());
            act.executeActivation(this);
            act.clear();
        } finally {
            this.popScope();
            this.matchErrors = outer;
        }
    }

    /** While true (reset retracting every fact), no-agenda rules do not fire. */
    private boolean firingSuspended = false;

    /** While true ({@link #withoutFiring}), the rules' matches count as fired. */
    private boolean restoring = false;

    boolean isRestoring() {
        return this.restoring;
    }

    /**
     * Makes changes that put the engine back to a state it had, without any rule reacting to them:
     * a match of a no-agenda rule counts as fired, and modification actions are not run. Only the
     * cubes follow the facts. The agenda's activations come and go as usual. This is how a pooled
     * engine is restored after a request.
     */
    public void withoutFiring(Runnable changes) {
        boolean outer = this.restoring;
        this.restoring = true;
        try {
            changes.run();
        } finally {
            this.restoring = outer;
        }
    }

    /** Whether the rule is the one defcube generated to keep its cube. */
    public boolean keepsCube(Rule rule) {
        for (String name : this.workingMem.getCubes()) {
            if (this.workingMem.getCube(name) instanceof Defcube cube
                    && cube.getUpdateRule() == rule) {
                return true;
            }
        }
        return false;
    }

    /**
     * How deep the firings below may nest. A no-agenda rule's action fires the rules it makes true
     * before the next action runs, so a chain of such rules nests once per firing; from this depth
     * on a firing waits until the actions before it are done (a rule that counts by modifying its
     * own fact overflowed the stack before 1000).
     */
    private static final int MAX_NESTED_FLUSHES = 100;

    private int nestedFlushes = 0;

    void flushPendingRetracts() {
        if (this.firingSuspended || this.nestedFlushes == MAX_NESTED_FLUSHES) {
            return;
        }
        this.nestedFlushes++;
        try {
            flushPending();
        } finally {
            this.nestedFlushes--;
        }
    }

    private void flushPending() {
        while (!this.pendingRetracts.isEmpty() || !this.pendingFirings.isEmpty()) {
            if (!this.pendingRetracts.isEmpty()) {
                Fact fact = this.pendingRetracts.remove(0);
                try {
                    this.retractFact(fact);
                } catch (RetractException e) {
                    log.debug(e.toString(), e);
                }
                continue;
            }
            // a match retracted meanwhile cancelled its firing (cancelPendingFiring); checking
            // the facts here instead missed a multislot pattern's facts and dropped the firing
            // of an exists that still held
            Activation act = this.pendingFirings.remove(0);
            if (this.restoring && !keepsCube(act.getRule())) {
                if (act instanceof LinkedActivation match) {
                    match.setFired(true);
                }
            } else {
                this.fireActivation(act);
            }
        }
    }

    /**
     * this is useful for debugging purposes. clips allows the user to fire 1 rule at a time.
     *
     * @param count
     * @return
     */
    public int fire(int count) throws ExecuteException {
        // a negative count runs to the end, as (run -1) does in CLIPS (it fired nothing)
        return fireUpTo(count < 0 ? Integer.MAX_VALUE : count);
    }

    /**
     * this is the normal fire. it will fire all the rules that have matched completely.
     *
     * @return
     */
    public int fire() {
        return fireUpTo(Integer.MAX_VALUE);
    }

    /**
     * Fires at most limit activations. (fire n) and (fire) share this, so both honour halt, the
     * focus stack and pending temporal retracts. A rule's scope is popped even when its actions
     * throw.
     */
    private int fireUpTo(int limit) {
        this.halted = false;
        this.flushPendingRetracts();
        if (this.workingMem.getCurrentFocus().getActivationCount() == 0
                && !this.workingMem.popFocus()) {
            return 0;
        }
        // we reset the rules fire count
        this.firingcount = 0;
        Activation actv = null;
        if (this.workingMem.profileFire()) {
            this.profileStats.startFire();
        }
        try {
            // drain the module in focus; when an auto-focus rule pushed a module, fall back to
            // the previous focus once that module's agenda is empty
            do {
                // test the count first: nextActivation removes the activation it returns
                while (this.firingcount < limit
                        && (actv = this.workingMem.getCurrentFocus().nextActivation(this))
                                != null) {
                    try {
                        if (this.workingMem.watchRules()) {
                            this.writeMessage(
                                    "==> fire: " + actv.toPPString() + Constants.LINEBREAK, "t");
                        }
                        execute(actv);
                        this.firingcount++;
                    } catch (ExecuteException e) {
                        log.debug(e.toString(), e);
                    }
                    this.flushPendingRetracts();
                    if (this.halted) {
                        break;
                    }
                }
            } while (!this.halted && this.firingcount < limit && this.workingMem.popFocus());
        } finally {
            if (this.workingMem.profileFire()) {
                this.profileStats.endFire();
            }
        }
        return this.firingcount;
    }

    /**
     * method is used to fire an activation immediately
     *
     * @param act
     */
    protected void fireActivation(Activation act) {
        if (act != null) {
            if (this.workingMem.watchRules()) {
                this.writeMessage("==> fire: " + act.toPPString() + Constants.LINEBREAK, "t");
            }
            try {
                execute(act);
                this.firingcount++;
            } catch (ExecuteException e) {
                log.debug(e.toString(), e);
            }
        }
    }

    /**
     * Method returns a list of the rules that fired
     *
     * @return
     */
    public List<Rule> getRulesFired() {
        ArrayList<Rule> list = new ArrayList<>();
        list.addAll(this.rulesFired.keySet());
        return list;
    }

    public int getRulesFiredCount() {
        return this.firingcount;
    }

    // ----- defmodule related methods ----- //

    /**
     * Method returns the current focus. Only the rules in the current focus will be fired.
     * Activations in other modules will not be fired until the focus is changed to it.
     *
     * @return
     */
    public Module getCurrentFocus() {
        return this.workingMem.getCurrentFocus();
    }

    public boolean addModule(String name) {
        if (this.workingMem.addModule(name) == null) {
            return false;
        } else {
            return true;
        }
    }

    public Module addModule(String name, boolean setfocus) {
        Module mod = this.workingMem.addModule(name);
        if (setfocus) {
            this.workingMem.setCurrentModule(mod);
        }
        return mod;
    }

    public @Nullable Module removeModule(String name) {
        return this.workingMem.removeModule(name);
    }

    public @Nullable Module findModule(String name) {
        return this.workingMem.findModule(name);
    }

    /**
     * The rules a written rule name denotes: {@code M::name} in module M, a bare name in the focus
     * module; an or rule's name gives all its members. Empty when there are none (or no module M).
     */
    public List<Rule> findRules(String name) {
        int sep = name.indexOf("::");
        if (sep > 0) {
            Module mod = findModule(name.substring(0, sep));
            return mod == null ? new ArrayList<>() : mod.findRules(name.substring(sep + 2));
        }
        return getCurrentFocus().findRules(name);
    }

    /**
     * The deffacts a written name denotes: {@code M::name} in module M, a bare name in the focus
     * module; null when there is none.
     */
    public @Nullable Deffacts findDeffacts(String name) {
        int sep = name.indexOf("::");
        if (sep > 0) {
            Module mod = findModule(name.substring(0, sep));
            return mod == null ? null : mod.getDeffacts(name.substring(sep + 2));
        }
        return getCurrentFocus().getDeffacts(name);
    }

    /** The first of {@link #findRules}, or null. */
    public @Nullable Rule findRule(String name) {
        List<Rule> rules = findRules(name);
        return rules.isEmpty() ? null : rules.get(0);
    }

    /**
     * Add a new Cube definition. Unlike deftemplates, cubes are global and aren't specific to
     * modules. A cube is available to all modules currently defined in the engine.
     *
     * @param cube
     */
    public void addCube(Cube cube) {
        this.workingMem.addCube(cube);
    }

    /**
     * Get the cube by the name
     *
     * @param name
     * @return
     */
    public @Nullable Cube getCube(String name) {
        return this.workingMem.getCube(name);
    }

    /**
     * Remove the cube from the engine by the name
     *
     * @param name
     * @return
     */
    public @Nullable Cube removeCube(String name) {
        return this.workingMem.removeCube(name);
    }

    public List<String> getCubes() {
        return this.workingMem.getCubes();
    }

    /**
     * find a function by the name. The name is not the class name. It is the name the function
     * returns in Function.getName().
     *
     * @param name
     * @return
     */
    public @Nullable Function findFunction(String name) {
        return this.functionRegistry.find(name);
    }

    /**
     * find the template starting with other modules and ending with the main module.
     *
     * @param name
     * @return
     */
    public @Nullable Template findTemplate(String name) {
        return this.templates.findTemplate(name);
    }

    /** {@link #findTemplate(String)} as seen from a module instead of the focus. */
    public @Nullable Template findTemplate(String name, Module from) {
        return this.templates.findTemplate(name, from);
    }

    // -------- method for declaring an object ------------------ //

    /**
     * declare an object using the qualified class name, template and parent. The method will lookup
     * the class. If it fails to find the class, it will throw a ClassNotFoundException.
     */
    public void declareObject(
            String className, @Nullable String templateName, @Nullable String parent)
            throws ClassNotFoundException {
        this.templates.declareObject(className, templateName, parent);
    }

    /**
     * Declare the object using the fully qualified class name for the template name.
     *
     * @param obj
     */
    public void declareObject(Class<?> obj) {
        declareObject(obj, null, null);
    }

    /**
     * Declare a class with a specific template name
     *
     * @param obj
     * @param templateName
     */
    public void declareObject(Class<?> obj, @Nullable String templateName) {
        declareObject(obj, templateName, null);
    }

    /**
     * @param obj
     * @param templateName
     * @param parent - the parent template
     */
    public void declareObject(
            Class<?> obj, @Nullable String templateName, @Nullable String parent) {
        this.templates.declareObject(obj, templateName, parent);
    }

    /**
     * Method removes class declaration from the engine. First it checks to see if the template is
     * used by a rule. If it is used, the class won't be removed until the rules have been removed
     * also.
     *
     * @param clzz
     */
    public boolean removeObjectType(Class<?> clzz) {
        return this.templates.removeObjectType(clzz);
    }

    /**
     * Declare a cube, so the rule engine can assert cubes and pattern match against it in rules.
     *
     * @param cube
     */
    public void declareCube(Cube cube) {
        this.templates.declareCube(cube);
    }

    /**
     * Convienance method for looking up the Deftemplate for a given Class type. the method is used
     * internally when assertObject(List) is called.
     *
     * @param clazz
     * @return
     */
    public @Nullable Deftemplate findDeftemplate(Class<?> clazz) {
        return this.templates.findDeftemplate(clazz);
    }

    public @Nullable Defclass findDeclassByTemplate(String templateName) {
        return this.templates.findDefclassByTemplate(templateName);
    }

    /**
     * In situations where the domain model uses JAXB style objects, we may want to Associate the
     * concrete class with a given deftemplate. if the Clazz object has already been declared, the
     * method will throw an exception.
     *
     * @param clazz
     * @param template
     */
    public void addAssociation(Class<?> clazz, Deftemplate template)
            throws TemplateAssociationException {
        this.templates.addAssociation(clazz, template);
    }

    /**
     * method will try to find the defclass using the Template name. If no defclass is found, method
     * will throw an exception. If it was found, method looks up the Deftemplate using the Class and
     * adds the association.
     *
     * @param clazz
     * @param templateName
     * @throws TemplateAssociationException
     */
    public void addAssociation(Class<?> clazz, String templateName)
            throws TemplateAssociationException {
        this.templates.addAssociation(clazz, templateName);
    }

    /**
     * Lookup the Defclass in the defclass HashMap.
     *
     * @param clazz
     * @return
     */
    public @Nullable Defclass findDefclass(Class<?> clazz) {
        return this.templates.findDefclass(clazz);
    }

    /**
     * Convienance method for looking up the Defclass by the template name. Some times we use this
     * from functions to quickly lookup the defclass.
     *
     * @param templateName
     * @return
     */
    public @Nullable Defclass findDefclassByTemplate(String templateName) {
        return this.templates.findDefclassByTemplate(templateName);
    }

    /**
     * Return a Set of the declass instances
     *
     * @return
     */
    public Set<Map.Entry<Object, Defclass>> getDefclasses() {
        return this.templates.getDefclasses();
    }

    /**
     * Implementation will lookup the defclass for a given object by using the Class as the key.
     *
     * @param key
     * @return
     */
    public @Nullable Defclass findDefclass(Object key) {
        return this.templates.findDefclass(key);
    }

    /**
     * The Defclass to read and write an object with: that of the template it was asserted under,
     * which may be a superclass's, or of its own class when it isn't asserted.
     */
    public @Nullable Defclass defclassOf(Object instance) {
        Fact fact = getShadowFact(instance);
        Defclass asserted =
                fact == null ? null : findDefclassByTemplate(fact.getDeftemplate().getName());
        return asserted != null ? asserted : findDefclass(instance);
    }

    public @Nullable Defclass findDefclassByName(String key) {
        return this.templates.findDefclassByName(key);
    }

    /**
     * method is specifically for templates that are declared in the shell and do not have a
     * corresponding java class.
     *
     * @param temp
     */
    public void declareTemplate(Template temp) {
        this.templates.declareTemplate(temp);
    }

    /**
     * To explicitly deploy a custom function, call the method with an instance of the function
     *
     * @param func
     */
    public void declareFunction(Function func) {
        this.functionRegistry.declare(func);
    }

    /**
     * In some cases, we may want to declare a function under an alias. For example, Add can be
     * alias as "+".
     *
     * @param alias
     * @param func
     */
    public void declareFunction(String alias, Function func) throws FunctionException {
        this.functionRegistry.declare(alias, func);
    }

    /**
     * Method will create an instance of the function and declare it. Once a function is declared,
     * it can be used. All custom functions must be declared before they can be used.
     *
     * @param name
     */
    public @Nullable Function declareFunction(String name) throws ClassNotFoundException {
        return this.functionRegistry.declare(name);
    }

    /**
     * Remove a function using the Function class
     *
     * @param function
     */
    public void removeFunction(Function function) {
        this.functionRegistry.remove(function);
    }

    /**
     * Method will create in instance of the FunctionGroup class and load the functions.
     *
     * @param name
     */
    public void declareFunctionGroup(String name) throws ClassNotFoundException {
        this.functionRegistry.declareGroup(name);
    }

    /**
     * Method will register the function of the FunctionGroup .
     *
     * @param functionGroup FunctionGroup with the functions to register.
     */
    public void declareFunctionGroup(FunctionGroup functionGroup) {
        this.functionRegistry.declareGroup(functionGroup);
    }

    public void removeFunctionGroup(FunctionGroup functionGroup) {
        this.functionRegistry.removeGroup(functionGroup);
    }

    /**
     * Returns a list of the function groups. If a function is not in a group, get the complete list
     * of functions using getAllFunctions instead.
     *
     * @return
     */
    public List<FunctionGroup> getFunctionGroups() {
        return this.functionRegistry.groups();
    }

    /**
     * Returns a collection of the function instances
     *
     * @return
     */
    public Collection<Function> getAllFunctions() {
        return this.functionRegistry.all();
    }

    public void declareDefquery(Query query) {
        // a query of the same name is replaced, as a rule is
        this.queries.put(query.getName(), query);
    }

    public void declareGraphQuery(GraphQuery query) {
        this.graphQueries.put(query.getName(), query);
    }

    public @Nullable Query getDefquery(String name) {
        // the query runs on its own network, which is reset before every run
        return this.queries.get(name);
    }

    public @Nullable Query removeDefquery(String name) {
        return this.queries.remove(name);
    }

    public @Nullable GraphQuery getGraphQuery(String name) {
        return this.graphQueries.get(name);
    }

    public @Nullable GraphQuery removeGraphQuery(String name) {
        return this.graphQueries.remove(name);
    }

    public List<Measure> getAllMeasures() {
        return this.functionRegistry.allMeasures();
    }

    public @Nullable Measure findMeasure(String name) {
        return this.functionRegistry.findMeasure(name);
    }

    public void declareMeasure(Measure measure) {
        this.functionRegistry.declareMeasure(measure);
    }

    public void declareMeasureGroup(MeasureGroup measureGroup) {
        this.functionRegistry.declareMeasureGroup(measureGroup);
    }

    // ------------- Methods for loading the ruleset ------------------ //

    /**
     * pass a filename to load the rules. The implementation uses BatchFunction to load the file. An
     * error in the file is written to the engine's output and the rest of the file is loaded.
     *
     * @return whether the file was read and everything in it parsed and ran
     */
    public boolean loadRuleset(String filename) {
        requireOpen();
        BatchFunction bf = (BatchFunction) findFunction(BatchFunction.BATCH);
        Parameter[] params = new Parameter[] {new ValueParam(ValueType.STRING, filename)};
        ReturnVector result = bf.executeFunction(this, params);
        return Boolean.TRUE.equals(result.firstReturnValue().getValue());
    }

    /**
     * load the rules from an inputstream. The implementation uses the Batch function to load the
     * input. A syntax error is written to the engine's output and the rest is loaded; an error
     * while an expression runs is thrown.
     *
     * @return whether everything in the stream parsed
     */
    public boolean loadRuleset(InputStream ins) {
        if (ins == null) {
            return false;
        }
        requireOpen();
        BatchFunction bf = (BatchFunction) findFunction(BatchFunction.BATCH);
        return bf.parse(this, ins, null);
    }

    public RootNode getRootNode() {
        return this.root;
    }

    public void declareDefglobal(String name, Object value) {
        this.workingMem.getDefglobals().defineDefglobal(name, value);
    }

    /** A defglobal whose value is an expression, which (reset) evaluates again. */
    public void declareDefglobal(String name, Object value, @Nullable Parameter expression) {
        this.workingMem.getDefglobals().defineDefglobal(name, value, expression);
    }

    /**
     * The value of a global, named with its asterisks ({@code "*limit*"}), or of a variable bound
     * at the top level ({@code "x"}); null if there is none.
     */
    public @Nullable Object getDefglobalValue(String name) {
        return this.workingMem.getDefglobals().getValue(name);
    }

    public DefglobalMap getDefglobalMap() {
        return this.workingMem.getDefglobals();
    }

    public void removeDefglobal(String name) {
        this.workingMem.getDefglobals().removeDefglobal(name);
    }

    /**
     * Defines the constructs in the text, rules, templates, functions and so on, as the build
     * function does. A call such as (assert ...) is not run; {@link #loadRuleset(InputStream)} runs
     * any CLIPS.
     *
     * @return false when the text does not parse, a construct cannot be defined (the reason is in
     *     the engine's output) or it holds anything else
     */
    public boolean build(String text) {
        requireOpen();
        Function f = this.findFunction(BuildFunction.BUILD);
        ValueParam p = new ValueParam(ValueType.STRING, text);
        Parameter[] params = new Parameter[] {p};
        return f.executeFunction(this, params).firstReturnValue().getBooleanValue();
    }

    // -------------- Get / Set methods --------------------- //

    /**
     * The current implementation will check to see if the variable is a defglobal. If it is, it
     * will return the value. If not, it will see if there is an active rule and try to get the
     * local bound value.
     *
     * @param name
     * @return
     */
    public @Nullable Object getBinding(String name) {
        return this.workingMem.getBinding(name);
    }

    /**
     * This is the main method for setting the bindings. The current implementation will check to
     * see if the name of the variable begins and ends with "*". If it does, it will declare it as a
     * defglobal. Otherwise, it will try to add it to the rule being fired. Note: might need to have
     * add one for shell variables later.
     *
     * @param key
     * @param value
     */
    public void setBindingValue(String key, @Nullable Object value) {
        this.workingMem.setBindingValue(key, value);
    }

    /**
     * when a rule is active, it should push itself into the scopes. when the rule is done, it has
     * to pop itself out of scope. The same applies to interpretedFunctions.
     *
     * @param s
     */
    public void pushScope(Scope s) {
        this.workingMem.pushScope(s);
    }

    /** pop a scope out of the stack */
    public void popScope() {
        this.workingMem.popScope();
    }

    /* TODO - check if might be used
    public void setInterpretedFunction(InterpretedFunction f) {
        this.intrFunction = f;
    }
    */

    /**
     * set the focus to a different module
     *
     * @param moduleName
     */
    public void setFocus(String moduleName) {
        Module mod = this.workingMem.findModule(moduleName);
        if (mod != null) {
            this.workingMem.setCurrentModule(mod);
        }
    }

    /**
     * Rete class contains a list of items that can be watched. Call the method with one of the four
     * types:<br>
     * activations<br>
     * all<br>
     * facts<br>
     * rules<br>
     *
     * @param type
     */
    public void setWatch(Watch what) {
        watch(what, true);
    }

    /**
     * Call the method with the type to unwatch activations<br>
     * facts<br>
     * rules<br>
     *
     * @param type
     */
    public void setUnWatch(Watch what) {
        watch(what, false);
    }

    private void watch(Watch what, boolean on) {
        switch (what) {
            case ACTIVATIONS -> this.workingMem.getAgenda().setWatch(on);
            case FACTS -> this.workingMem.setWatchFact(on);
            case RULES -> this.workingMem.setWatchRules(on);
            case ALL -> {
                this.workingMem.getAgenda().setWatch(on);
                this.workingMem.setWatchFact(on);
                this.workingMem.setWatchRules(on);
            }
        }
    }

    public void setWatchQuery(String name) {
        Query q = this.queries.get(name);
        if (q != null) {
            q.setWatch(true);
        } else {
            GraphQuery gq = this.getGraphQuery(name);
            if (gq != null) {
                gq.setWatch(true);
            }
        }
    }

    public void setUnWatchQuery(String name) {
        Query q = this.queries.get(name);
        if (q != null) {
            q.setWatch(false);
        }
    }

    public void setQueryTime(String name, long time) {
        Query q = this.queries.get(name);
        if (q != null) {
            ((Defquery) q).setElapsedTime(time);
        }
    }

    public long getQueryTime(String name) {
        Query q = this.queries.get(name);
        if (q != null) {
            return ((Defquery) q).getElapsedTime();
        }
        return 0;
    }

    /**
     * To turn on profiling, call the method with the appropriate parameter. The parameters are
     * defined in Rete class as static int values.
     *
     * @param type
     */
    public void setProfile(Profile what) {
        profile(what, true);
    }

    /**
     * To turn off profiling, call the method with the appropriate parameter. The parameters are
     * defined in Rete class as static int values.
     *
     * @param type
     */
    public void setProfileOff(Profile what) {
        profile(what, false);
    }

    private void profile(Profile what, boolean on) {
        switch (what) {
            case ADD_ACTIVATION -> this.workingMem.getAgenda().setProfileAdd(on);
            case ASSERT -> this.workingMem.setProfileAssert(on);
            case FIRE -> this.workingMem.setProfileFire(on);
            case RETRACT -> this.workingMem.setProfileRetract(on);
            case RM_ACTIVATION -> this.workingMem.getAgenda().setProfileRemove(on);
            case ALL -> {
                this.workingMem.getAgenda().setProfileAdd(on);
                this.workingMem.setProfileAssert(on);
                this.workingMem.setProfileFire(on);
                this.workingMem.setProfileRetract(on);
                this.workingMem.getAgenda().setProfileRemove(on);
            }
        }
    }

    // --------------- methods for getting facts and counts ----------------- //

    /**
     * return a list of all the facts including deffacts and shadow of objects
     *
     * @return
     */
    public List<Fact> getAllFacts() {
        return this.workingMem.getAllFacts();
    }

    /**
     * Return a list of the objects asserted in the working memory
     *
     * @return
     */
    public List<Object> getObjects() {
        return this.workingMem.getObjects();
    }

    /**
     * Return a list of all facts which are not shadows of Objects.
     *
     * @return
     */
    public List<?> getDeffacts() {
        return this.workingMem.getDeffacts();
    }

    /**
     * return just the number of deffacts
     *
     * @return
     */
    public int getDeffactCount() {
        return this.workingMem.getDeffactMap().size();
    }

    /**
     * get the shadow for the object
     *
     * @param key
     * @return
     */
    public @Nullable Fact getShadowFact(Object key) {
        Fact f = (Fact) this.workingMem.getDynamicFacts().get(key);
        if (f == null) {
            f = (Fact) this.workingMem.getStaticFacts().get(key);
        }
        return f;
    }

    /**
     * changed the implementation so it searches for the fact by id. Starting with the HashMap for
     * deffact, dynamic facts and finally static facts.
     *
     * @param id
     * @return
     */
    public @Nullable Fact getFactById(long id) {
        return this.workingMem.getFactById(id);
    }

    // ----- method for adding output streams for spools ----- //
    /**
     * this method is for adding printwriters for spools. the purpose of the spool function is to
     * dump everything out to a file.
     */
    public void addPrintWriter(String name, Writer writer) {
        this.output.addPrintWriter(name, writer);
    }

    /**
     * It is up to spool function to make sure it removes the printer writer and closes it properly.
     *
     * @param name
     * @return
     */
    public @Nullable PrintWriter removePrintWriter(String name) {
        return this.output.removePrintWriter(name);
    }

    /**
     * Opens a file as a named router (the CLIPS open): mode "r" to read, "w" to write, "a" to
     * append. Output sent to the name goes to the file alone.
     */
    public void openRouter(String router, String file, String mode) throws java.io.IOException {
        this.output.open(router, file, mode);
    }

    /** Registers a writer as a named router; output sent to the name goes to it alone. */
    public void openRouter(String router, Writer writer) {
        this.output.open(router, writer);
    }

    /** The names of the routers (open) or openRouter opened and nothing has closed yet. */
    public java.util.Set<String> getRouters() {
        return this.output.routers();
    }

    /** Closes one router, or all of them when the name is null. */
    public boolean closeRouter(@Nullable String router) {
        return this.output.close(router);
    }

    /** The next line from a reader router, or from the terminal for "t"; null at the end. */
    public @Nullable String readLine(String router) {
        return this.output.readLine(router);
    }

    /** Where reading from "t" gets its lines; the interactive shell installs itself here. */
    public void setInputSupplier(java.util.function.@Nullable Supplier<String> supplier) {
        this.output.setInputSupplier(supplier);
    }

    // ----- method for writing messages out ----- //
    /**
     * The method is called by classes to write watch, profiling and other messages to the output
     * stream. There maybe 1 or more outputstreams.
     *
     * @param msg
     */
    public void writeMessage(String msg) {
        writeMessage(msg, "t");
    }

    /**
     * Whether output to a router goes anywhere: to the terminal ("t") or an open file. One to "nil"
     * does not, and a name that is not open for writing is reported on the terminal.
     */
    public boolean acceptsOutput(String router) {
        return this.output.accepts(router);
    }

    /**
     * Writes a message to a router, as printout does: an open file, or with "t" the terminal, which
     * is the channel that sent the running command and every registered PrintWriter. (A spool is
     * one.)
     *
     * @param msg
     * @param output the router's name; see {@link #acceptsOutput}
     */
    public void writeMessage(String msg, String output) {
        this.output.write(msg, output);
    }

    /**
     * The method will print out the node. It is up to the method to check if pretty printer is true
     * and call the appropriate node method to get the string. TODO - need to implement this
     *
     * @param node
     */
    public void writeMessage(BaseNode node) {}

    // ------------------ methods for assert, retract and modify facts ----------------- //

    /**
     * the method calls WorkingMemory.assertObject
     *
     * @param data
     * @param template
     * @param statc
     * @param shadow
     * @throws AssertException
     */
    public void assertObject(Object data, @Nullable String template, boolean statc, boolean shadow)
            throws AssertException {
        this.workingMem.assertObject(data, template, statc, shadow);
    }

    /**
     * the method is used to assert temporal objects. Call the method with the an optional effective
     * time and required expiration time.
     *
     * @param data
     * @param template
     * @param effective
     * @param expiration
     * @param statc
     * @throws AssertException
     */
    public void assertTemporalObject(
            Object data,
            @Nullable String template,
            Instant effective,
            Instant expiration,
            boolean statc)
            throws AssertException {
        this.workingMem.assertTemporalObject(data, template, effective, expiration, statc);
    }

    /**
     * By default assertObjects will assert with shadow and dynamic. It also assumes the classes
     * aren't using an user defined template name.
     *
     * @param objs
     * @throws AssertException
     */
    public void assertObjects(List<?> objs) throws AssertException {
        this.workingMem.assertObjects(objs);
    }

    /**
     * @param data
     */
    public void retractObject(Object data) throws RetractException {
        this.workingMem.retractObject(data);
    }

    /**
     * Modify will call retract with the old fact, followed by updating the fact instance and
     * asserting the fact.
     *
     * @param data
     */
    public void modifyObject(Object data) throws AssertException, RetractException {
        this.workingMem.modifyObject(data);
    }

    /**
     * This method is explicitly used to assert facts.
     *
     * @param fact
     * @param statc - if the fact should be static, assert with true
     */
    public void assertFact(Fact fact) throws AssertException {
        this.workingMem.assertFact(fact);
    }

    /**
     * Asserts a fact of a template from slot names and values, for a caller that has plain Java
     * values: null is nil (the empty list for a multislot), a List or an array the value of a
     * multislot, and a slot that is not given keeps its default.
     *
     * @return the fact in working memory: the new one, or the equal fact that was already there
     * @throws IllegalArgumentException for an unknown template or slot, or a value its slot's type
     *     does not take
     */
    public Fact assertFact(String template, Map<String, ?> values) throws AssertException {
        // a null name too (it was a NullPointerException)
        Template known = template == null ? null : findTemplate(template);
        if (!(known instanceof Deftemplate found)) {
            throw new IllegalArgumentException("no template named " + template);
        }
        List<Slot> slots = new ArrayList<>();
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            slots.add(javaSlot(found, entry.getKey(), entry.getValue()));
        }
        Fact fact = found.createFact(slots.toArray(), -1);
        assertFact(fact);
        Fact live = currentFact(fact);
        return live != null ? live : fact;
    }

    /**
     * Changes slots of a fact, as {@code (modify)} does: the fact is replaced by one with the same
     * id, and nothing happens when no value differs.
     *
     * @param fact a fact that is or was in working memory; a modify since is followed
     * @return the fact in working memory now
     * @throws RetractException when the fact was retracted
     * @throws IllegalArgumentException for an unknown slot, a value its slot's type does not take,
     *     or the fact of a Java object
     */
    public Fact modifyFact(Fact fact, Map<String, ?> values)
            throws RetractException, AssertException {
        if (!(currentFact(fact) instanceof Deffact live)) {
            throw new RetractException("modify: f-" + fact.getFactId() + " does not exist");
        }
        if (live.getObjectInstance() != null) {
            throw new IllegalArgumentException(
                    "modify: f-" + live.getFactId() + " is the fact of a Java object");
        }
        Template template = live.getDeftemplate();
        BaseSlot[] updates = new BaseSlot[values.size()];
        int next = 0;
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            int column = template.getColumnIndex(entry.getKey());
            if (column == -1) {
                throw new IllegalArgumentException(
                        "template " + template.getName() + " has no slot named " + entry.getKey());
            }
            Slot slot = javaSlot(template, entry.getKey(), entry.getValue());
            slot.setId(column);
            updates[next++] = slot;
        }
        Deffact updated = live.copyForModify();
        updated.updateSlots(this, updates);
        updated.checkSlotTypes();
        if (updated.slotEquals(live)) {
            return live;
        }
        modifyFact(live, updated);
        Fact now = currentFact(updated);
        return now != null ? now : updated;
    }

    /**
     * A slot from a Java value. Null for a multislot is the empty list (it was a list of one nil),
     * and a list for a single-field slot is refused whatever its length (an empty one was ignored
     * by assertFact).
     */
    private static Slot javaSlot(Template template, String name, @Nullable Object value) {
        boolean multi = template.getSlot(name) instanceof MultiSlot;
        Object[] list = null;
        if (value instanceof Collection<?> several) {
            list = several.toArray();
        } else if (value instanceof Object[] several) {
            list = several;
        } else if (value != null && value.getClass().isArray()) {
            // an int[] or other primitive array: its elements are the fields (the array itself
            // was stored as the slot's one field)
            list = (Object[]) Defclass.boxArray(value);
        } else if (value == null && multi) {
            list = new Object[0];
        }
        if (list == null) {
            return new Slot(name, value == null ? Symbol.NIL : value);
        }
        if (!multi && template.getSlot(name) != null) {
            throw new IllegalArgumentException(
                    "slot " + name + " of " + template.getName() + " takes one value, not a list");
        }
        return new MultiSlot(name, javaList(name, list));
    }

    private static Object[] javaList(String name, Object[] list) {
        Object[] copy = new Object[list.length];
        for (int i = 0; i < list.length; i++) {
            Object field = list[i];
            if (field instanceof Collection || field instanceof Map || isArray(field)) {
                // a list in a list was stored as the Java object
                throw new IllegalArgumentException(
                        "slot "
                                + name
                                + ": a field of a multislot is one value, not a list or map");
            }
            copy[i] = field == null ? Symbol.NIL : field;
        }
        return copy;
    }

    private static boolean isArray(@Nullable Object value) {
        return value != null && value.getClass().isArray();
    }

    /**
     * The facts of a template, in fact-id order, each as its slot names and values in the
     * template's order: a symbol is its name, nil is null and a multislot's value a List. Empty
     * when there is no such template.
     */
    public List<Map<String, @Nullable Object>> getFactValues(String template) {
        List<Map<String, @Nullable Object>> rows = new ArrayList<>();
        Template found = findTemplate(template);
        if (found == null) {
            return rows;
        }
        List<Fact> facts = new ArrayList<>();
        for (Object fact : this.workingMem.getDeffactMap().values()) {
            if (fact instanceof Fact f && f.getDeftemplate() == found) {
                facts.add(f);
            }
        }
        facts.sort(java.util.Comparator.comparingLong(Fact::getFactId));
        BaseSlot[] slots = found.getAllSlots();
        for (Fact fact : facts) {
            Map<String, @Nullable Object> row = new LinkedHashMap<>();
            for (BaseSlot slot : slots) {
                Object value = Symbol.toJava(fact.getSlotValue(slot.getId()));
                row.put(
                        slot.getName(),
                        value instanceof Object[] list
                                ? java.util.Collections.unmodifiableList(
                                        java.util.Arrays.asList(list))
                                : value);
            }
            rows.add(row);
        }
        return rows;
    }

    /** The names of a template's slots, in its order; empty when there is no such template. */
    public List<String> getSlotNames(String template) {
        List<String> names = new ArrayList<>();
        Template found = findTemplate(template);
        if (found != null) {
            for (BaseSlot slot : found.getAllSlots()) {
                names.add(slot.getName());
            }
        }
        return names;
    }

    /**
     * Method is for asserting a temporal fact
     *
     * @param fact
     * @param expirationTime
     * @throws AssertException
     */
    public void assertFact(
            TemporalFact fact, Instant effectiveTime, @Nullable Instant expirationTime)
            throws AssertException {
        this.workingMem.assertFact(fact, effectiveTime, expirationTime);
    }

    /**
     * retract by fact id is slower than retracting by the deffact instance. the method will find
     * the fact and then call retractFact(Deffact)
     *
     * @param id
     */
    public void retractById(long id) throws RetractException {
        // by the index of fact ids (it searched every fact)
        Fact ft = this.workingMem.getFactById(id);
        if (ft == null) {
            // (retract 99) answered TRUE
            throw new RetractException("no fact f-" + id);
        }
        if (ft.getObjectInstance() != null) {
            // a shadow fact: the object goes too, so it can be asserted again and a property
            // change does not bring the fact back
            retractObject(ft.getObjectInstance());
        } else {
            retractFact(ft);
        }
    }

    /**
     * Retract a fact directly
     *
     * @param fact
     * @throws RetractException
     */
    public void retractFact(Fact fact) throws RetractException {
        this.workingMem.retractFact(fact);
    }

    /**
     * Modify retracts the old fact and asserts the new fact. Unlike assertFact, modifyFact will not
     * check to see if the fact already exists. This is because the old fact would already be
     * unique.
     *
     * @param old
     * @param newfact
     */
    /**
     * The fact in working memory now for a fact a rule matched: the fact itself, or, when a modify
     * replaced it since, the replacement (the fact with the same id). Answers null when no fact has
     * its id any more (it was retracted).
     */
    /**
     * Whether a template is in use: a fact of it exists, a rule matches it (its node has
     * successors) or a query names it. (The slots' node counts start at one and never return to
     * zero, so they cannot tell.)
     */
    public boolean templateInUse(Template template) {
        for (Object fact : this.workingMem.getDeffactMap().values()) {
            if (fact instanceof Fact f && f.getDeftemplate() == template) {
                return true;
            }
        }
        for (Object fact : this.workingMem.getDynamicFacts().values()) {
            if (fact instanceof Fact f && f.getDeftemplate() == template) {
                return true;
            }
        }
        for (Object fact : this.workingMem.getStaticFacts().values()) {
            if (fact instanceof Fact f && f.getDeftemplate() == template) {
                return true;
            }
        }
        if (templateMatched(template)) {
            return true;
        }
        for (Module mod : this.workingMem.getModules()) {
            for (Deffacts deffacts : mod.getAllDeffacts()) {
                if (deffacts.uses(this, template)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether a rule or a query matches facts of the template. */
    private boolean templateMatched(Template template) {
        ObjectTypeNode otn = this.workingMem.getRuleCompiler().getObjectTypeNode(template);
        if (otn != null && otn.getSuccessorNodes().length > 0) {
            return true;
        }
        for (Query query : this.queries.values()) {
            if (uses(query.getConditions(), template)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Takes a cube off the engine with its fact, its template and the rule that keeps it, unless a
     * rule or a query reads the cube.
     *
     * @return false when the cube is in use, and nothing was removed
     */
    public boolean undefineCube(Cube cube) throws RetractException {
        Template template = findTemplate(cube.getName());
        if (template != null && templateMatched(template)) {
            return false;
        }
        Rule update = cube instanceof Defcube defcube ? defcube.getUpdateRule() : null;
        if (update != null && update.getModule() != null) {
            update.getModule().removeRule(update, this, this.workingMem);
        }
        retractObject(cube);
        this.templates.undeclareCube(cube);
        removeCube(cube.getName());
        return true;
    }

    /** Whether one of a query's conditions, those inside a group included, is of the template. */
    private static boolean uses(org.morendo.rule.Condition[] conditions, Template template) {
        for (org.morendo.rule.Condition c : conditions) {
            if (c instanceof org.morendo.rule.ObjectCondition oc
                    ? template.getName().equals(oc.getTemplateName())
                    : c instanceof org.morendo.rule.NotAndCondition group
                            && uses(group.getConditions(), template)) {
                return true;
            }
        }
        return false;
    }

    /** The module that holds a template, or null. */
    public @Nullable Module moduleOf(Template template) {
        for (Module mod : this.workingMem.getModules()) {
            if (mod.containsTemplate(template.getName())
                    && mod.getTemplate(template.getName()) == template) {
                return mod;
            }
        }
        return null;
    }

    public @Nullable Fact currentFact(Fact fact) {
        if (this.workingMem.getDeffactMap().get(fact.equalityIndex()) == fact) {
            return fact;
        }
        return getFactById(fact.getFactId());
    }

    public void modifyFact(Fact old, Fact newfact) throws RetractException, AssertException {
        beginChange();
        try {
            retractFact(old);
            assertFact(newfact);
        } finally {
            endChange();
        }
    }

    // -------------- method for reseting the rule engine ----------------- //

    /**
     * The CLIPS reset: retracts every fact, asserts the initial fact again, then the facts of every
     * deffacts of every module in definition order, and finally re-asserts the Java objects that
     * were asserted. Fact numbering restarts at 1 when no objects are asserted.
     */
    /**
     * Retracts the initial fact and asserts a fresh one, so that the rules it alone satisfies (no
     * patterns, a leading not or test) are activated again.
     */
    public void renewInitialFact() {
        beginChange();
        try {
            for (Fact fact : new ArrayList<>(getAllFacts())) {
                if (fact.getDeftemplate() instanceof InitialFact) {
                    try {
                        this.workingMem.retractFact(fact);
                    } catch (RetractException e) {
                        log.debug(e.toString(), e);
                    }
                }
            }
            assertInitialFact();
        } finally {
            endChange();
        }
    }

    public void resetAll() {
        beginChange();
        try {
            this.profileStats.reset();
            // no rule fires while every fact goes (a not that the retracts unblock)
            this.firingSuspended = true;
            try {
                for (Fact fact : new ArrayList<>(this.workingMem.getDeffacts())) {
                    this.workingMem.retractFact(fact);
                }
            } catch (RetractException e) {
                log.debug(e.toString(), e);
            } finally {
                this.firingSuspended = false;
                this.pendingFirings.clear();
                this.pendingRetracts.clear();
            }
            // the rows' facts are gone; their removals were dropped with the other firings
            for (String name : this.workingMem.getCubes()) {
                this.workingMem.getCube(name).clearData();
            }
            if (this.workingMem.getStaticFacts().isEmpty()
                    && this.workingMem.getDynamicFacts().isEmpty()) {
                this.lastFactId = 1;
            }
            // MAIN is in focus again and the focus stack is empty, as in CLIPS: a reset after
            // (defmodule B) used to leave B in focus, so MAIN's rules never fired
            this.workingMem.resetFocus();
            // globals go back to their defglobal values first, so deffacts see them
            this.workingMem.getDefglobals().resetValues();
            assertInitialFact();
            try {
                assertDeffacts();
            } catch (AssertException e) {
                this.writeMessage(e.getMessage() + Constants.LINEBREAK, Constants.DEFAULT_OUTPUT);
            }
            // their shadow facts went with every other fact above: retracting them a second time
            // (resetObjects) left a stale activation behind a not join
            try {
                assertObjects();
            } catch (AssertException e) {
                log.debug(e.toString(), e);
            }
        } finally {
            endChange();
        }
    }

    /**
     * Asserts the shadow fact of every object asserted, static ones first. The maps are copied
     * first, and an object whose fact a rule retracted or replaced meanwhile (a no-agenda rule
     * fires during the assert) is skipped: iterating the maps themselves threw
     * ConcurrentModificationException.
     */
    private void assertObjects() throws AssertException {
        for (Map<Object, Object> objects :
                List.of(this.workingMem.getStaticFacts(), this.workingMem.getDynamicFacts())) {
            for (Map.Entry<Object, Object> entry : new ArrayList<>(objects.entrySet())) {
                if (objects.get(entry.getKey()) == entry.getValue()) {
                    Fact fact = (Fact) entry.getValue();
                    // as fresh as the deffacts' facts (a temporal window counted from the first
                    // assert)
                    fact.renewTimeStamp();
                    this.workingMem.assertFact(fact);
                }
            }
        }
    }

    /** Asserts the facts of every deffacts, module by module, and returns how many. */
    public int assertDeffacts() throws AssertException {
        beginChange();
        try {
            int count = 0;
            // one deffacts that fails does not stop the others (an error that was not an
            // AssertException stopped the reset, and the objects were not asserted again)
            List<String> errors = new ArrayList<>();
            for (Module mod : this.workingMem.getModules()) {
                for (Deffacts dfs : new ArrayList<>(mod.getAllDeffacts())) {
                    try {
                        count += dfs.assertFacts(this);
                    } catch (AssertException | RuntimeException e) {
                        errors.add(e.getMessage());
                    }
                }
            }
            if (!errors.isEmpty()) {
                throw new AssertException(String.join(Constants.LINEBREAK, errors));
            }
            return count;
        } finally {
            endChange();
        }
    }

    /**
     * Puts a rule back on the agenda for every match that already fired (the CLIPS refresh) and
     * returns the number of activations added; rules without an agenda answer 0.
     */
    public int refreshRule(Rule rule) {
        tick();
        if (rule.getTerminalNode() instanceof TerminalNode2 tnode) {
            return tnode.refresh(this, this.workingMem);
        }
        return 0;
    }

    /** Method will retract the objects and re-assert them. It does not reset the deffacts. */
    public void resetObjects() {
        beginChange();
        try {
            try {
                this.workingMem.getAgenda().startReset();

                // copies: a rule may retract an object meanwhile
                for (Object ft : new ArrayList<>(this.workingMem.getStaticFacts().values())) {
                    this.workingMem.retractFact((Fact) ft);
                }
                for (Object ft : new ArrayList<>(this.workingMem.getDynamicFacts().values())) {
                    this.workingMem.retractFact((Fact) ft);
                }
                // now assert
                this.workingMem.getAgenda().endReset();
                assertObjects();
            } catch (RetractException e) {
                log.debug(e.toString(), e);
            } catch (AssertException e) {
                log.debug(e.toString(), e);
            }
        } finally {
            endChange();
        }
    }

    /**
     * Method will retract all the deffacts and then re-assert them. Reset does not reset the
     * objects. To reset both the facts and objects, call resetAll. resetFacts handles deffacts
     * which are not derived from objects.
     */
    public void resetFacts() {
        beginChange();
        try {
            try {
                this.workingMem.getAgenda().startReset();

                List<?> facts = new ArrayList<>(this.workingMem.getDeffactMap().values());
                Iterator<?> itr = facts.iterator();
                while (itr.hasNext()) {
                    Fact ft = (Fact) itr.next();
                    this.workingMem.retractFact(ft);
                }

                // now assert
                this.workingMem.getAgenda().endReset();

                itr = facts.iterator();
                while (itr.hasNext()) {
                    Fact ft = (Fact) itr.next();
                    ft.renewTimeStamp();
                    this.workingMem.assertFact(ft);
                }
            } catch (RetractException e) {
                log.debug(e.toString(), e);
            } catch (AssertException e) {
                log.debug(e.toString(), e);
            }
        } finally {
            endChange();
        }
    }

    /**
     * This is temporary, it should be replaced with something like the current
     * factHandleFactory().newFactHandle()
     *
     * @return
     */
    public long nextFactId() {
        return this.lastFactId++;
    }

    /** The change clock: one tick per fact asserted or retracted, rule added or rule refreshed. */
    private long changeClock = 0;

    private long ruleOrdinals = 0;

    private long activationSequence = 0;

    /**
     * Starts a new change (an assertion, a retraction, a rule definition, a refresh); the
     * activations it makes carry its number, and the depth strategy fires the newest change's
     * activations first, as CLIPS does.
     */
    public long tick() {
        return ++this.changeClock;
    }

    /** The current change number. */
    public long changeClock() {
        return this.changeClock;
    }

    /** The next rule definition number. */
    public long nextRuleOrdinal() {
        return ++this.ruleOrdinals;
    }

    /** The next activation number, in the order activations reach the agenda. */
    public long nextActivationSequence() {
        return ++this.activationSequence;
    }

    public Agenda getAgenda() {
        return this.workingMem.getAgenda();
    }

    /**
     * return the next rete node id for a new node
     *
     * @return
     */
    public int nextNodeId() {
        return ++this.lastNodeId;
    }

    /**
     * peak at the next node id. Do not use this method to get an id for the next node. only
     * nextNodeId() should be used to create new rete nodes.
     *
     * @return
     */
    public int peakNextNodeId() {
        return this.lastNodeId + 1;
    }

    public RuleCompiler getRuleCompiler() {
        return this.workingMem.getRuleCompiler();
    }

    public QueryCompiler getQueryCompiler() {
        return this.queryCompiler;
    }

    public GraphQueryCompiler getGraphQueryCompiler() {
        return this.graphQueryCompiler;
    }

    /** The profiling counters of this engine alone. */
    public ProfileStats getProfileStats() {
        return this.profileStats;
    }

    public WorkingMemory getWorkingMemory() {
        return this.workingMem;
    }

    public Strategy getStrategy() {
        return this.workingMem.getStrategy();
    }

    public ActivationList getActivationList() {
        return this.workingMem.getCurrentFocus().getAllActivations();
    }

    public int getObjectCount() {
        return this.workingMem.getDynamicFacts().size() + this.workingMem.getStaticFacts().size();
    }

    public void setValidateRules(boolean val) {
        this.workingMem.getRuleCompiler().setValidateRule(val);
    }

    public boolean getValidateRules() {
        return this.workingMem.getRuleCompiler().getValidateRule();
    }

    /// Map methods
    // The node memories are keyed by facts and indexes whose hash codes are identity based,
    // so the maps keep insertion order: iteration, and with it the order in which matches
    // reach the agenda, is then the same from one run to the next.
    public <K, V> Map<K, V> newMap() {
        return new LinkedHashMap<>();
    }

    public <K, V> Map<K, V> newLocalMap() {
        return new LinkedHashMap<>();
    }

    public <K, V> Map<K, V> newAlphaMemoryMap(String name) {
        return new LinkedHashMap<>();
    }

    public <K, V> Map<K, V> newLinkedHashmap(String name) {
        return new LinkedHashMap<>();
    }

    public <K, V> Map<K, V> newBetaMemoryMap(String name) {
        return new LinkedHashMap<>();
    }

    public <K, V> Map<K, V> newTerminalMap() {
        return new LinkedHashMap<>();
    }

    public <K, V> Map<K, V> newClusterableMap(String name) {
        return new LinkedHashMap<>();
    }

    /**
     * Method calls modifyObject to notify the engine the object has changed. No optimization at
     * this point in time. Later on we can check to make sure the object actually changed, but that
     * shouldn't be necessary if the class checks the field before calling propertyChange.
     *
     * @param event
     */
    public void propertyChange(PropertyChangeEvent event) {
        Object source = event.getSource();
        try {
            this.modifyObject(source);
        } catch (RetractException e) {
            log.debug(e.toString(), e);
        } catch (AssertException e) {
            log.debug(e.toString(), e);
        }
    }

    /**
     * Add a listener if it isn't already a listener
     *
     * @param listen
     */
    public void addEngineEventListener(EngineEventListener listen) {
        if (!this.listeners.contains(listen)) {
            this.listeners.add(listen);
        }
    }

    /**
     * remove a listener
     *
     * @param listen
     */
    public void removeEngineEventListener(EngineEventListener listen) {
        this.listeners.remove(listen);
    }

    /**
     * For now, this is not implemented
     *
     * @param event
     */
    public void ruleAdded(CompileEvent event) {
        this.log.info("added: " + event.getMessage());
    }

    /**
     * For now, this is not implemented
     *
     * @param event
     */
    public void ruleRemoved(CompileEvent event) {
        this.log.info(event.getMessage());
    }

    /** The reason is logged at level INFO: the engine's output has it as well. */
    public void compileError(CompileEvent event) {
        this.log.info(event.getMessage());
    }

    public MessageRouter getMessageRouter() {
        return router;
    }

    public Deftemplate getInitFact() {
        return initFact;
    }
}
