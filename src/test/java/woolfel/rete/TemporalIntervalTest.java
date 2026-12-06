package woolfel.rete;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/** A temporal element with interval-time collects its matches and releases them in batches. */
public class TemporalIntervalTest {

    static final String RULE =
            """
            (deftemplate sell (slot sym))
            (deftemplate buy (slot sym))
            (defrule pair
              (sell (sym ?s))
              (temporal (declare ?tv (relative-time 60) (interval-time 1)) (buy (sym ?s)))
            =>
              (printout t "pair " ?s crlf))
            """;

    static void load(Rete engine, String text) {
        engine.loadRuleset(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void releasesTheBatchAfterTheIntervalWithoutAFunction() throws Exception {
        Rete engine = new Rete();
        try {
            load(engine, RULE + "(assert (sell (sym \"A\"))) (assert (buy (sym \"A\")))");
            assertEquals(0, engine.fire(), "nothing is released before the interval is over");
            Thread.sleep(1100);
            load(engine, "(assert (sell (sym \"B\")))");
            assertEquals(1, engine.fire(), "the next fact after the interval releases the batch");
        } finally {
            engine.close();
        }
    }

    @Test
    public void doesNotReleaseAMatchRetractedWhileWaiting() throws Exception {
        Rete engine = new Rete();
        try {
            load(
                    engine,
                    RULE
                            + "(assert (sell (sym \"A\"))) (bind ?b (assert (buy (sym \"A\"))))"
                            + " (retract ?b)");
            Thread.sleep(1100);
            load(engine, "(assert (sell (sym \"B\")))");
            assertEquals(0, engine.fire());
        } finally {
            engine.close();
        }
    }

    /** Bugs-03 6.13: the matches of a batch wait for the interval though their facts age. */
    @Test
    public void releasesMatchesWhoseFactsHaveLeftTheWindow() throws Exception {
        // a new tuple on the left, with the key of the old one, or a new fact on the right
        for (String next : new String[] {"(sell (sym a) (n 2))", "(buy (sym b))"}) {
            Rete engine = new Rete();
            try {
                load(
                        engine,
                        """
                        (deftemplate sell (slot sym) (slot n))
                        (deftemplate buy (slot sym))
                        (defrule pair
                          (sell (sym ?s) (n ?n))
                          (temporal (declare ?tv (relative-time 1) (interval-time 1)) (buy (sym ?s)))
                        =>
                          (printout t "pair " ?s ?n crlf))
                        (assert (sell (sym a) (n 1)))
                        (assert (buy (sym a)))
                        """);
                assertEquals(0, engine.fire());
                Thread.sleep(1100);
                load(engine, "(assert " + next + ")");
                assertEquals(1, engine.fire(), next);
            } finally {
                engine.close();
            }
        }
    }

    /** Bugs-03 6.13: in a query the window counts back from the time the query runs. */
    @Test
    public void aQueryAppliesTheWindow() throws Exception {
        Rete engine = new Rete();
        try {
            load(
                    engine,
                    """
                    (deftemplate e (slot n))
                    (deftemplate k (slot n))
                    (defquery first (declare (variables ?p))
                      (temporal (declare ?t (relative-time 1)) (e (n ?n))))
                    (defquery later (declare (variables ?p)) (k (n ?n))
                      (temporal (declare ?t (relative-time 1)) (e (n ?n))))
                    (assert (k (n 1)))
                    (assert (k (n 2)))
                    (assert (e (n 1)))
                    """);
            assertEquals(1, rows(engine, "first"));
            assertEquals(1, rows(engine, "later"));
            Thread.sleep(1100);
            assertEquals(0, rows(engine, "first"));
            assertEquals(0, rows(engine, "later"));
            load(engine, "(assert (e (n 2)))");
            assertEquals(1, rows(engine, "first"));
            assertEquals(1, rows(engine, "later"));
        } finally {
            engine.close();
        }
    }

    private static int rows(Rete engine, String query) {
        return engine.getDefquery(query)
                .executeQuery(
                        engine,
                        engine.getWorkingMemory(),
                        new Parameter[] {new ValueParam(ValueType.OBJECT, 0)})
                .size();
    }
}
