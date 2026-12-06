package woolfel.rete;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.morendo.messagerouter.MessageEvent;
import org.morendo.messagerouter.StreamChannel;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;

import java.io.PipedReader;
import java.io.PipedWriter;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Regression tests for the defects listed in the third bug analysis (Bugs-03). */
public class Bugs03Test {

    /** Runs CLIPS text in a fresh engine and returns what it printed, lines joined by '|'. */
    static String run(String clips) {
        return Bugs02Test.run(clips);
    }

    // ---- 4.4: insert$ past the end appends, nth$ outside the list is nil

    @Test
    public void listIndexesOutsideTheList() {
        assertEquals(
                "(a b z) (z) (z a b)|nil nil nil a",
                run(
                        """
                        (bind ?l (create$ a b))
                        (printout t (insert$ ?l 9 z) " " (insert$ (create$) 5 z) " "
                          (insert$ ?l 1 z) crlf)
                        (printout t (nth$ 0 ?l) " " (nth$ -3 ?l) " " (nth$ 5 ?l) " " (nth$ 1 ?l)
                          crlf)
                        """));
    }

    // ---- 6.7: load-graph with another module in focus

    @Test
    public void loadGraphFindsTheTemplatesFromAnyModule() {
        assertEquals(
                "TRUE",
                run(
                        """
                        (bind ?n (length$ (load-graph ./samples/graphquery/graphdata.clp)))
                        (defmodule B)
                        (bind ?m (length$ (load-graph ./samples/graphquery/graphdata.clp)))
                        (printout t (and (> ?n 0) (eq ?n ?m)) crlf)
                        """));
    }

    // ---- 7.4: a failure in the parser doesn't end a stream channel

    @Test
    public void streamChannelSurvivesAParserFailure() throws Exception {
        Rete engine = new Rete();
        try (PipedWriter input = new PipedWriter();
                PipedReader reader = new PipedReader(input)) {
            StreamChannel channel =
                    engine.getMessageRouter().openChannel("bugs03-stream", (Reader) reader);
            input.write("(+ 1 1e999999999999)\n");
            input.flush();
            awaitEvent(channel, MessageEvent.Type.PARSE_ERROR);
            input.write("(+ 1 2)\n");
            input.flush();
            assertEquals("3", awaitEvent(channel, MessageEvent.Type.RESULT));
        } finally {
            engine.close();
        }
    }

    /** Waits for the channel's next event of a type and returns its text. */
    private static String awaitEvent(StreamChannel channel, MessageEvent.Type type)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            List<MessageEvent> events = new ArrayList<>();
            channel.fillEventList(events);
            for (MessageEvent event : events) {
                if (event.getType() == type) {
                    Object message = event.getMessage();
                    return message instanceof ReturnVector rv
                            ? rv.firstReturnValue().getStringValue()
                            : String.valueOf(message);
                }
            }
            Thread.sleep(10);
        }
        throw new AssertionError("no " + type + " event within 10 seconds");
    }

    // ---- queries; each runs on these facts

    private static final String QUERY_FACTS =
            """
            (deftemplate a (slot x) (slot y) (slot z))
            (deftemplate b (slot x) (slot y) (slot z))
            (deftemplate c (slot x) (slot y) (slot z))
            (assert (a (x 1) (y 2) (z 1)))
            (assert (a (x 3) (y 1) (z 2)))
            (assert (b (x 1) (y 2) (z 1)))
            (assert (b (x 3) (y 3) (z 4)))
            (assert (c (x 2) (y 2) (z 9)))
            """;

    /** The number of rows a query of one parameter, ?p, gives for each value. */
    private static String rows(String patterns, int... values) {
        StringBuilder text = new StringBuilder(QUERY_FACTS);
        text.append("(defquery q (declare (variables ?p)) ").append(patterns).append(")\n");
        for (int value : values) {
            text.append("(printout t (length$ (run-query q ").append(value).append(")) \" \")\n");
        }
        return run(text.toString());
    }

    // ---- 6.4: a parameter read in a later pattern's expression

    @Test
    public void aQueryParameterIsReadInEveryPattern() {
        assertEquals("1 0", rows("(a (x ?p)) (c (y ?v&=(+ ?p 1)))", 1, 3));
        assertEquals("1 1 0", rows("(a (y ?p)) (a (y =(+ ?p 0)))", 1, 2, 3));
        assertEquals("1 1 0", rows("(a (z ?p)) (c (x ?p|2))", 1, 2, 3));
        assertEquals("1 0", rows("(b (z ?p)) (not (c (x =(+ ?p 1))))", 4, 1));
        assertEquals("1 0", rows("(a (x ?p)) (b (x ?w)) (test (> ?w (* ?p 2)))", 1, 3));
    }

    @Test
    public void aQueryParameterDoesNotChangeTheTemplatesDefault() {
        assertEquals(
                "nil",
                run(
                        """
                        (deftemplate b (slot z))
                        (assert (b (z 1)))
                        (defquery q (declare (variables ?p)) (b (z ?p&:(>= 1 (+ ?p 0)))))
                        (run-query q 7)
                        (assert (b))
                        (do-for-fact ((?f b)) (neq ?f:z 1) (printout t ?f:z crlf))
                        """));
    }

    // ---- graph queries; each runs on this graph, with the type "n" for its parameter ?p

    private static final String GRAPH =
            """
            (Node (id "1") (label "A") (nodeType "n") (weight 1))
            (Node (id "2") (label "B") (nodeType "n") (weight 2))
            (Node (id "3") (label "C") (nodeType "c") (weight 3))
            (Edge (id "10") (source "1") (target "2") (weight 5))
            (Edge (id "11") (source "2") (target "3") (weight 1))
            (Edge (id "12") (source "2") (target "2") (weight 9))
            """;

    /** The number of rows a graph query gives. */
    private static String graphRows(String patterns) throws Exception {
        Path data = Files.createTempFile("morendo-graph", ".clp");
        try {
            Files.writeString(data, GRAPH);
            return run(
                    """
                    (defgraphquery g (declare (variables ?p)) %s)
                    (bind ?d (load-graph "%s"))
                    (printout t (length$ (run-graph-query ?d g "n")) crlf)
                    """
                            .formatted(patterns, data.toString().replace("\\", "/")));
        } finally {
            Files.deleteIfExists(data);
        }
    }

    // ---- 6.7: a predicate relating two patterns of a graph query

    @Test
    public void aGraphQueryPredicateRelatesTwoPatterns() throws Exception {
        assertEquals(
                "2",
                graphRows(
                        "(Node (nodeType ?p) (id ?i) (weight ?w)) (Edge (source ?i) (weight"
                                + " ?x&:(> ?x ?w)))"));
        // the rows after a not are the patterns', not the conditions'
        assertEquals(
                "2",
                graphRows(
                        "(Node (nodeType ?p) (id ?i)) (not (Edge (source ?i) (weight 5))) (Edge"
                                + " (source ?i) (target ?t)) (Node (id ?t))"));
    }

    // ---- 6.2: a variable repeated in one pattern of a query

    @Test
    public void aQueryComparesAVariableRepeatedInAPattern() throws Exception {
        assertEquals("1", rows("(b (x ?v) (y ?v))", 0));
        assertEquals("1", rows("(b (x ?v) (y ~?v))", 0));
        assertEquals("1", rows("(a (x ?w)) (b (x ?w) (y ?v) (z ~?v) (y ~2))", 0));
        assertEquals("1", rows("(a (x ?p)) (not (b (x ?v) (y ?v) (z 5)))", 1));
        assertEquals("0", rows("(a (x ?p)) (not (b (x ?v) (y ?v)))", 1));
        assertEquals("1", graphRows("(Node (nodeType ?p) (id ?i)) (Edge (source ?i) (target ?i))"));
    }

    @Test
    public void aParameterIsNotOneOfThePatternsVariables() {
        // (y ?v&:(> ?v ?p)) read ?p from the slot x that also names it
        assertEquals("1 0", rows("(b (x ?p) (y ?v&:(> ?v ?p)))", 1, 3));
    }

    // ---- 6.1: a negated parameter

    @Test
    public void aQueryFiltersOutANegatedParameter() throws Exception {
        assertEquals("0 1", rows("(c (x ~?p))", 2, 1));
        assertEquals("1 0 1", rows("(c (y ?v&~?p))", 1, 2, 3));
        assertEquals("1 0 0", rows("(b (x ~?p) (y ?p))", 2, 1, 3));
        assertEquals("1 0", rows("(a (x ?p)) (not (b (x ~?p) (z 4)))", 3, 1));
        assertEquals("1 0", rows("(b (x ?v) (z ?w&~?p&~?v))", 9, 4));
        assertEquals("1", graphRows("(Node (nodeType ~?p) (id ?i))"));
    }

    // ---- 6.3: a predicate on a parameter or a repeated variable keeps the equality

    @Test
    public void aQueryPredicateKeepsItsVariablesEquality() {
        assertEquals("0 1 0", rows("(b (z ?p&:(<= ?p 4)))", 0, 4, 5));
        assertEquals("1 0", rows("(b (y ?v) (x ?p&:(= 2 ?v)))", 1, 3));
        assertEquals("1 0", rows("(a (z ?v)) (b (x ?v&:(neq ?p 2)))", 1, 2));
        assertEquals("1", rows("(b (x ?v) (y ?v&:(> ?v 1)))", 0));
        assertEquals("0", rows("(b (x ?v) (y ?v&:(> ?v 3)))", 0));
        assertEquals("1 0", rows("(a (x ?w)) (c (x ?p&:(> ?p ?w)))", 2, 1));
    }
}
