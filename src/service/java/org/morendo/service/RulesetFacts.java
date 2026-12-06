package org.morendo.service;

import org.apache.logging.log4j.LogManager;
import org.morendo.rete.Deffact;
import org.morendo.rete.Fact;
import org.morendo.rete.InitialFact;
import org.morendo.rete.Rete;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.util.FactUtils;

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

    private static final Map<Rete, List<Fact>> FACTS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private RulesetFacts() {}

    /** Records copies of the plain facts in the engine, but its initial fact, in fact-id order. */
    public static void record(Rete engine) {
        List<Fact> facts = new ArrayList<>();
        for (Object item : FactUtils.sortFacts(engine.getAllFacts())) {
            if (item instanceof Deffact fact
                    && fact.getObjectInstance() == null
                    && !(fact.getDeftemplate() instanceof InitialFact)) {
                facts.add(fact.cloneFact());
            }
        }
        FACTS.put(engine, facts);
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
                    for (Fact fact : FACTS.getOrDefault(engine, List.of())) {
                        try {
                            engine.assertFact(((Deffact) fact).cloneFact());
                        } catch (AssertException e) {
                            LogManager.getLogger(RulesetFacts.class).warn(e.toString(), e);
                            failures.add(e.toString());
                        }
                    }
                });
        return application.loadInitialData(engine) && failures.isEmpty();
    }
}
