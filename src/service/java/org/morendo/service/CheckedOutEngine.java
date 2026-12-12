package org.morendo.service;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.morendo.rete.AgendaSnapshot;
import org.morendo.rete.Cube;
import org.morendo.rete.DefglobalMap;
import org.morendo.rete.Fact;
import org.morendo.rete.Module;
import org.morendo.rete.Rete;
import org.morendo.rete.Strategy;
import org.morendo.rete.WorkingMemory;
import org.morendo.rule.Rule;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * What a pooled engine held when a request checked it out, to put it back to that state for the
 * next request. Used by both kinds of engine context.
 */
public final class CheckedOutEngine {

    private static final Logger log = LogManager.getLogger(CheckedOutEngine.class);

    private final Rete engine;

    /**
     * The facts present at check-out (the initial data), by identity: a request that retracts or
     * modifies one of them changes the initial data.
     */
    private final Set<Fact> initial = identitySet();

    /** The highest fact id at check-out; facts above it belong to the request. */
    private long mark = 0;

    /**
     * The rules and deffacts at check-out, and the modules, templates and functions, all by
     * identity.
     */
    private final Set<Object> rules;

    private final Set<Object> definitions;

    /** The matches waiting to fire at check-out, with their order and the focus. */
    private final AgendaSnapshot agenda;

    private final DefglobalMap.Snapshot globals;

    private final Set<AutoCloseable> resources;

    private final Settings settings;

    /** The strategy, what is watched, what is profiled and the open files. */
    private record Settings(
            Strategy strategy,
            boolean activations,
            boolean facts,
            boolean rules,
            boolean[] profiled,
            Set<String> routers) {

        static Settings of(Rete engine) {
            WorkingMemory memory = engine.getWorkingMemory();
            return new Settings(
                    memory.getStrategy(),
                    memory.getAgenda().watch(),
                    memory.watchFact(),
                    memory.watchRules(),
                    new boolean[] {
                        memory.profileAssert(),
                        memory.profileFire(),
                        memory.profileRetract(),
                        memory.getAgenda().profileAdd(),
                        memory.getAgenda().profileRemove()
                    },
                    engine.getRouters());
        }

        void restore(Rete engine) {
            WorkingMemory memory = engine.getWorkingMemory();
            if (memory.getStrategy() != this.strategy) {
                memory.setStrategy(this.strategy);
            }
            memory.getAgenda().setWatch(this.activations);
            memory.setWatchFact(this.facts);
            memory.setWatchRules(this.rules);
            // what (profile ...) timed: it stayed on for every later request
            memory.setProfileAssert(this.profiled[0]);
            memory.setProfileFire(this.profiled[1]);
            memory.setProfileRetract(this.profiled[2]);
            memory.getAgenda().setProfileAdd(this.profiled[3]);
            memory.getAgenda().setProfileRemove(this.profiled[4]);
            for (String router : engine.getRouters()) {
                if (!this.routers.contains(router)) {
                    engine.closeRouter(router);
                }
            }
        }
    }

    public CheckedOutEngine(Rete engine) {
        this.engine = engine;
        for (Fact fact : engine.getAllFacts()) {
            if (isData(fact)) {
                this.initial.add(fact);
            }
            this.mark = Math.max(this.mark, fact.getFactId());
        }
        this.rules = rules(engine);
        this.definitions = definitions(engine);
        this.agenda = new AgendaSnapshot(engine);
        this.globals = engine.getDefglobalMap().snapshot();
        this.resources = engine.getResources();
        this.settings = Settings.of(engine);
    }

    /** A cube's fact is not data: it is replaced whenever a source fact comes or goes. */
    private static boolean isData(Fact fact) {
        return !(fact.getObjectInstance() instanceof Cube);
    }

    private static <T> Set<T> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    private static Collection<Module> modules(Rete engine) {
        return new ArrayList<>(engine.getWorkingMemory().getModules());
    }

    private static Set<Object> rules(Rete engine) {
        Set<Object> rules = identitySet();
        for (Module module : modules(engine)) {
            rules.addAll(module.getAllRules());
            // the deffacts too: one a request added or removed changed every later (reset)
            rules.addAll(module.getAllDeffacts());
        }
        return rules;
    }

    private static Set<Object> definitions(Rete engine) {
        Set<Object> definitions = identitySet();
        for (Module module : modules(engine)) {
            definitions.add(module);
            definitions.addAll(module.getTemplates());
        }
        definitions.addAll(engine.getAllFunctions());
        return definitions;
    }

    /**
     * Whether the engine still has the application's definitions: exactly the rules and deffacts it
     * had, and every module, template and function. A template or function the request added does
     * no harm.
     */
    private boolean definitionsKept() {
        Set<Object> now = rules(this.engine);
        return now.size() == this.rules.size()
                && now.containsAll(this.rules)
                && definitions(this.engine).containsAll(this.definitions);
    }

    /**
     * Restores the engine before it goes back to its pool. An engine the request closed, (exit), is
     * left alone. One that cannot be put back is closed: its restore failed, its initial data did
     * not load again, or the request changed the application's definitions, (clear) for one. The
     * pool discards a closed engine and frees its slot, and the next request gets a new one. (Such
     * an engine went back to the pool, and every later request got it.)
     */
    public void restoreForPool(EnginePool pool) {
        if (this.engine.isClosed()) {
            return;
        }
        try {
            if (!definitionsKept()) {
                log.info("a request changed the rules or definitions of its engine; it is closed");
                EnginePool.closeQuietly(this.engine);
            } else if (!restore(pool)) {
                log.warn("the initial data did not load again into a pooled engine; it is closed");
                EnginePool.closeQuietly(this.engine);
            }
        } catch (RuntimeException | Error e) {
            // an Error too, a rule set's endless recursion for one: it left close() before the
            // check-in, and the slot was lost
            log.error("a pooled engine could not be restored; it is closed", e);
            EnginePool.closeQuietly(this.engine);
        }
    }

    private void retract(Fact fact) {
        try {
            if (fact.getObjectInstance() != null) {
                this.engine.retractObject(fact.getObjectInstance());
            } else {
                this.engine.retractFact(fact);
            }
        } catch (Exception e) {
            // an expression that failed on what is left; the fact is gone from every rule
            log.debug("retracting a request's fact: {}", e.toString());
        }
    }

    /**
     * Puts the engine back to the state its application gave it: the facts the request added go
     * (those above the fact-id mark); if the request retracted or modified a fact of the initial
     * data, every fact goes and the initial data is asserted again; the defglobals and the
     * variables of the top level, the strategy, the watches, the agenda and the focus are those of
     * the check-out, and files the request left open are closed. False when the initial data did
     * not load.
     */
    private boolean restore(EnginePool pool) {
        this.settings.restore(this.engine);
        Set<Fact> remaining = identitySet();
        // no rule reacts to the facts going: a no-agenda rule that became true half-way asserted
        // a fact about this request's data, which the next request found
        this.engine.withoutFiring(
                () -> {
                    for (Fact fact : new ArrayList<>(this.engine.getAllFacts())) {
                        if (fact.getFactId() > this.mark) {
                            retract(fact);
                        } else if (isData(fact)) {
                            remaining.add(fact);
                        }
                    }
                });
        // the globals and the variables of the top level: a value set with declareDefglobal, or a
        // (bind ?x ...) outside a rule, was there for the next request
        this.engine.getDefglobalMap().restore(this.globals);
        // a message client lives in a global, which is gone now
        this.engine.closeResourcesExcept(this.resources);
        boolean changed =
                remaining.size() != this.initial.size() || !this.initial.containsAll(remaining);
        if (changed && pool != null && !pool.getApplication().resetFacts(this.engine)) {
            return false;
        }
        // the agenda of the check-out, and not a refresh of every rule: that ordered the
        // activations by rule, so a reused engine fired in another order than a fresh one, and it
        // brought back matches that had fired while the rulesets were loaded
        if (!this.agenda.restore()) {
            // the initial data is not what it was (its file changed): the order is that of the
            // asserts just made
            for (Module module : modules(this.engine)) {
                for (Object rule : module.getAllRules()) {
                    this.engine.refreshRule((Rule) rule);
                }
            }
        }
        return true;
    }
}
