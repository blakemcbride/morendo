package org.morendo.service;

import org.apache.logging.log4j.LogManager;
import org.morendo.rete.Cube;
import org.morendo.rete.Deffact;
import org.morendo.rete.Fact;
import org.morendo.rete.InitialFact;
import org.morendo.rete.NSFact;
import org.morendo.rete.Rete;
import org.morendo.rete.TemporalFact;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.util.FactUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The facts an application's rulesets asserted into each of its engines, kept as copies so that
 * {@link RuleApplication#resetFacts} can put them back. A pooled engine whose request changed the
 * initial data got only the initial data back: the facts its rulesets asserted were lost, and the
 * initial fact stayed, so a rule with no patterns never fired again.
 */
public final class RulesetFacts {

    /** Asserts a recorded fact, or a fresh copy of a recorded object, into the engine. */
    private interface Saved {
        void assertInto(Rete engine) throws AssertException;
    }

    private static final Map<Rete, List<Saved>> FACTS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private RulesetFacts() {}

    /**
     * Records copies of the facts in the engine, but its initial fact, in fact-id order: those of
     * Java objects the rulesets asserted too, with (batch-objects ...) or a function of the
     * application's, as copies of the objects.
     */
    public static void record(Rete engine) {
        List<Saved> facts = new ArrayList<>();
        for (Object item : FactUtils.sortFacts(engine.getAllFacts())) {
            Fact fact = (Fact) item;
            if (fact.getObjectInstance() instanceof Cube
                    || fact.getDeftemplate() instanceof InitialFact) {
                continue; // a cube asserts its own fact
            }
            if (fact.getObjectInstance() != null) {
                facts.add(object(engine, fact));
            } else if (fact instanceof Deffact plain) {
                Fact copy = plain.cloneFact();
                facts.add(into -> into.assertFact(((Deffact) copy).cloneFact()));
            }
        }
        if (FACTS.put(engine, facts) == null) {
            // an object that cannot be copied may know the engine, its listener
            engine.addCloseHook(() -> FACTS.remove(engine));
        }
    }

    private static Saved object(Rete engine, Fact fact) {
        Object object = fact.getObjectInstance();
        Object copy = copy(object);
        String template = fact.getDeftemplate().getName();
        boolean fixed = engine.getWorkingMemory().getStaticFacts().containsKey(object);
        if (fact instanceof TemporalFact temporal) {
            Instant effective = Instant.ofEpochMilli(temporal.getEffectiveTime());
            Instant expiration = Instant.ofEpochMilli(temporal.getExpirationTime());
            return into ->
                    into.assertTemporalObject(copy(copy), template, effective, expiration, fixed);
        }
        boolean shadow = !(fact instanceof NSFact);
        return into -> into.assertObject(copy(copy), template, fixed, shadow);
    }

    private static Object copy(Object object) {
        return EngineObjects.copies(List.of(object), LogManager.getLogger(RulesetFacts.class))
                .get(0);
    }

    /**
     * Every fact of the engine goes; a fresh initial fact and the recorded facts come back, then
     * the application's initial data. False when something did not load.
     */
    public static boolean reset(Rete engine, RuleApplication application) {
        // the recorded facts include those the rules made of them: no rule fires until the
        // initial data is loaded
        List<String> failures = new ArrayList<>();
        engine.withoutFiring(
                () -> {
                    engine.clearObjects();
                    engine.clearFacts();
                    engine.renewInitialFact();
                    for (Saved fact : FACTS.getOrDefault(engine, List.of())) {
                        try {
                            fact.assertInto(engine);
                        } catch (AssertException e) {
                            LogManager.getLogger(RulesetFacts.class).warn(e.toString(), e);
                            failures.add(e.toString());
                        }
                    }
                });
        return application.loadInitialData(engine) && failures.isEmpty();
    }
}
