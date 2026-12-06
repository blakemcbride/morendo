package org.morendo.rete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import org.junit.jupiter.api.Test;
import org.morendo.rete.strategies.BreadthStrategy;
import org.morendo.rete.strategies.DepthStrategy;
import org.morendo.rete.strategies.RecencyStrategy;
import org.morendo.rule.Defrule;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The agenda's list keeps its activations sorted (Bugs-03 3.4) and fires them in the same order.
 */
public class ActivationListTest {

    /**
     * The same order, for a list that does not know it is fixed and compares them all each time.
     */
    private record Searched(Strategy strategy) implements Strategy {
        @Override
        public String getName() {
            return "searched";
        }

        @Override
        public void addActivation(ActivationList list, Activation act) {
            list.addActivation(act);
        }

        @Override
        public Activation nextActivation(ActivationList list) {
            return list.nextActivation();
        }

        @Override
        public int compare(Activation left, Activation right) {
            return this.strategy.compare(left, right);
        }
    }

    private final Random random = new Random(34);
    private final List<Defrule> rules = new ArrayList<>();
    private final Deftemplate template = new Deftemplate("a", null, new Slot[0]);
    private long sequence = 0;

    private LinkedActivation activation() {
        Deffact fact = new Deffact(this.template, null, new BaseSlot[0], this.random.nextInt(9));
        fact.setRecency(this.random.nextInt(9));
        LinkedActivation act =
                new LinkedActivation(
                        this.rules.get(this.random.nextInt(this.rules.size())),
                        new Index(new Fact[] {fact}));
        act.stamp(this.random.nextInt(5), this.sequence++);
        return act;
    }

    private static List<Long> sequences(ActivationList list) {
        return list.activations().stream()
                .map(act -> ((LinkedActivation) act).getSequence())
                .toList();
    }

    @Test
    public void theSortedListChoosesWhatTheSearchedOneDoes() {
        for (int idx = 0; idx < 4; idx++) {
            Defrule rule = new Defrule("r" + idx);
            rule.setOrdinal(idx);
            rule.setSalience(idx / 2);
            this.rules.add(rule);
        }
        Strategy[] strategies = {new DepthStrategy(), new BreadthStrategy(), new RecencyStrategy()};
        for (int round = 0; round < 300; round++) {
            Strategy strategy = strategies[round % strategies.length];
            LinkedActivationList sorted = new LinkedActivationList();
            sorted.setStrategy(strategy);
            sorted.setLazy(this.random.nextBoolean());
            LinkedActivationList searched = new LinkedActivationList();
            searched.setStrategy(new Searched(strategy));
            List<LinkedActivation> mine = new ArrayList<>();
            List<LinkedActivation> others = new ArrayList<>();
            for (int step = 0; step < 60; step++) {
                int what = this.random.nextInt(10);
                if (what < 6) {
                    LinkedActivation act = activation();
                    mine.add(act);
                    others.add(act.clone());
                    sorted.addActivation(act);
                    searched.addActivation(others.get(others.size() - 1));
                } else if (what < 8 && !mine.isEmpty()) {
                    // one that fired or went before is in no list and changes nothing
                    int which = this.random.nextInt(mine.size());
                    sorted.removeActivation(mine.get(which));
                    searched.removeActivation(others.get(which));
                } else if (what == 8) {
                    Activation next = sorted.nextActivation();
                    Activation other = searched.nextActivation();
                    assertEquals(
                            other == null ? null : ((LinkedActivation) other).getSequence(),
                            next == null ? null : ((LinkedActivation) next).getSequence());
                } else {
                    strategy = strategies[this.random.nextInt(strategies.length)];
                    sorted.setStrategy(strategy);
                    searched.setStrategy(new Searched(strategy));
                }
                assertEquals(searched.size(), sorted.size());
                assertEquals(sequences(searched), sequences(sorted));
            }
            List<Long> expected = sequences(sorted);
            assertEquals(expected, sequences(sorted.clone()));
            List<Long> fired = new ArrayList<>();
            while (!sorted.isEmpty()) {
                fired.add(((LinkedActivation) sorted.nextActivation()).getSequence());
            }
            assertEquals(expected, fired);
            assertNull(sorted.nextActivation());
        }
    }

    private static void run(Rete engine, String clips) {
        engine.loadRuleset(new ByteArrayInputStream(clips.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void aNewSalienceMovesTheActivationsOfTheRule() throws Exception {
        Rete engine = new Rete();
        try {
            run(engine, "(defrule one =>)\n(defrule two =>)\n(defrule three =>)\n");
            engine.getCurrentFocus().findRule("one").setSalience(200);
            List<String> order = new ArrayList<>();
            for (Activation act : engine.getCurrentFocus().listActivations()) {
                order.add(act.getRule().getName());
            }
            assertEquals(List.of("one", "three", "two"), order);
            engine.fire(1);
            assertEquals("one", engine.getRulesFired().get(0).getName());
        } finally {
            engine.close();
        }
    }

    @Test
    public void firingDoesNotSearchTheAgenda() {
        int count = 40000;
        StringBuilder text =
                new StringBuilder(
                        """
                        (deftemplate a (slot x))
                        (defrule r (declare (salience 5)) (a (x ?x)) =>)
                        (defrule s (declare (salience 1)) (a (x ?x)) =>)
                        """);
        for (int i = 0; i < count; i++) {
            text.append("(assert (a (x " + i + ")))\n");
        }
        Rete engine = new Rete();
        try {
            run(engine, text.toString());
            // more than 15 seconds when every firing compared all the activations
            assertTimeout(Duration.ofSeconds(8), () -> assertEquals(2 * count, engine.fire()));
        } finally {
            engine.close();
        }
    }
}
