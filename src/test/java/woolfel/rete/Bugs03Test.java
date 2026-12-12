package woolfel.rete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.morendo.messagerouter.MessageEvent;
import org.morendo.messagerouter.StreamChannel;
import org.morendo.rete.CompileEvent;
import org.morendo.rete.CompilerListener;
import org.morendo.rete.ConversionUtils;
import org.morendo.rete.Deffact;
import org.morendo.rete.Deftemplate;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.RuleBase;
import org.morendo.rete.Slot;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

import java.io.ByteArrayInputStream;
import java.io.PipedReader;
import java.io.PipedWriter;
import java.io.Reader;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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

    // ---- 2.1: an error while matching doesn't keep the fact from the other rules

    private static final String FAILING_RULES =
            """
            (deftemplate go (slot v))
            (deftemplate q (slot v))
            (defrule chk (q (v ?w)) (test (> ?w 3)) => (printout t "chk " ?w crlf))
            (defrule ntst (q (v ?w)) (not (test (> ?w 3))) => (printout t "ntst " ?w crlf))
            (defrule none (go) (not (q (v ?w))) => (printout t "none" crlf))
            (defrule pred (go (v ?g)) (not (q (v ?w&:(> (+ ?w 1) ?g))))
              => (printout t "pred " ?g crlf))
            (defrule xst (go (v ?g)) (exists (q (v ?w&:(> (+ ?w 1) ?g))))
              => (printout t "xst " ?g crlf))
            (defrule one (q (v ?w&:(> (+ ?w 1) 2))) => (printout t "one " ?w crlf))
            (defrule all (q (v ?w)) => (printout t "all " ?w crlf))
            (defrule act (go (v 9)) => (printout t "before" crlf) (assert (q (v def)))
              (printout t "after" crlf))
            """;

    private static final String NOT_A_NUMBER = "[ERROR] greater: expected a number, got ";

    @Test
    public void aMatchErrorDoesNotStopAnAssert() {
        assertEquals(
                NOT_A_NUMBER + "abc|all abc|none|pred 1",
                Bugs01Test.runLenient(
                        FAILING_RULES
                                + """
                                (assert (go (v 1)))
                                (assert (q (v abc)))
                                (fire)
                                (retract 3)
                                (fire)
                                """));
    }

    @Test
    public void aMatchErrorDoesNotStopAModifyOrTheOtherFacts() {
        assertEquals(
                "ntst 2|xst 1|one 2|all 2|" + NOT_A_NUMBER + "abc|all abc",
                Bugs01Test.runLenient(
                        FAILING_RULES
                                + """
                                (assert (go (v 1)))
                                (assert (q (v 2)))
                                (fire)
                                (modify 3 (v abc))
                                (fire)
                                """));
        // the deffacts after the failing one are asserted too, and the rule defined last is added
        assertEquals(
                NOT_A_NUMBER + "abc|all x|all abc|" + NOT_A_NUMBER + "abc|late",
                Bugs01Test.runLenient(
                        """
                        (deftemplate go (slot v))
                        (deftemplate q (slot v))
                        (defrule chk (q (v ?w&~x)) (test (> ?w 3)) => (printout t "chk" crlf))
                        (defrule all (q (v ?w)) => (printout t "all " ?w crlf))
                        (deffacts d (q (v abc)) (q (v x)))
                        (reset)
                        (fire)
                        (defrule late (q (v ?w&~x)) (or (test (> ?w 5)) (q (v x)))
                          => (printout t "late" crlf))
                        (fire)
                        """));
    }

    @Test
    public void aMatchErrorEndsTheActionsThatMadeIt() {
        assertEquals(
                "before|" + NOT_A_NUMBER + "def|all def",
                Bugs01Test.runLenient(
                        FAILING_RULES
                                + "(assert (go (v 9)))\n"
                                + "(undefrule none)\n"
                                + "(undefrule pred)\n"
                                + "(fire)\n"
                                + "(fire)\n"));
    }

    @Test
    public void aMatchErrorIsThrownToJavaOnceTheFactIsInEveryRule() throws Exception {
        Rete engine = new Rete();
        try {
            engine.loadRuleset(
                    new ByteArrayInputStream(FAILING_RULES.getBytes(StandardCharsets.UTF_8)));
            Deftemplate q = (Deftemplate) engine.findTemplate("q");
            Deffact fact = (Deffact) q.createFact(new Object[] {new Slot("v", "abc")}, -1);
            assertThrows(IllegalArgumentException.class, () -> engine.assertFact(fact));
            assertEquals(1, engine.fire());
        } finally {
            engine.close();
        }
    }

    // ---- 4.1: bind answers the value

    @Test
    public void bindAnswersTheValue() throws Exception {
        assertEquals(
                "5 (a b 3) ()|54|1 2 3 4|9 no",
                run(
                        """
                        (printout t (bind ?x 5) " " (bind ?y a b 3) " " (bind ?e (create$)) crlf)
                        (printout t (+ 1 (bind ?q 4)) ?q crlf)
                        (deffunction f (?i)
                          (while (< (bind ?i (+ ?i 1)) 4) do (printout t ?i " ")) ?i)
                        (printout t (f 0) crlf)
                        (deffunction sq (?x) (bind ?r (* ?x ?x)))
                        (deffunction g () (if (bind ?v FALSE) then yes else no))
                        (printout t (sq 3) " " (g) crlf)
                        """));
        Path file = Files.createTempFile("morendo-bind", ".txt");
        try {
            Files.writeString(file, "one\ntwo\n");
            assertEquals(
                    "[one]|[two]",
                    run(
                            """
                            (open "%s" f "r")
                            (while (neq (bind ?l (readline f)) EOF) do (printout t "[" ?l "]" crlf))
                            (close f)
                            """
                                    .formatted(file.toString().replace("\\", "/"))));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    // ---- 6.8: the filters of a cubequery

    private static final String CUBE =
            """
            (deftemplate sale (slot region) (slot year) (slot amount))
            (deftemplate ask (slot r) (slot lo) (slot hi))
            (defcube S <- (sale (region ?r) (year ?y) (amount ?a))
              (dimension Region ?r) (dimension Year ?y) (Total (sum ?a)))
            (assert (sale (region "east") (year 1) (amount 10)))
            (assert (sale (region "west") (year 1) (amount 100)))
            (assert (sale (region "north") (year 2) (amount 1000)))
            (assert (sale (region "east") (year 3) (amount 10000)))
            """;

    /** Runs CLIPS text after the cube's definition, without the name defcube prints. */
    private static String runCube(String clips) {
        return run(CUBE + clips).replaceFirst("^S\\|?", "");
    }

    /** What a rule with the cubequery prints: its ?x when it has one, and the Total ?t. */
    private static String slice(String filters) {
        return runCube(
                """
                (defrule slice (ask (r ?r) (lo ?lo) (hi ?hi)) (cubequery (S %s))
                  => (printout t %s ?t crlf))
                (assert (ask (r "west") (lo 1) (hi 3)))
                (fire)
                """
                        .formatted(filters, filters.contains("?x") ? "?x \" \"" : ""));
    }

    @Test
    public void aCubequeryFiltersByLiterals() {
        assertEquals("10010", slice("(Region \"east\") (Total ?t)"));
        assertEquals("1100", slice("(Region ~\"east\") (Total ?t)"));
        assertEquals("11010", slice("(Region \"east\"|\"north\") (Total ?t)"));
        assertEquals("1000", slice("(Region ~\"east\"&~\"west\") (Total ?t)"));
        assertEquals("east 10", slice("(Region ?x&\"east\") (Year 1) (Total ?t)"));
        assertEquals("nil 10110", slice("(Region ?x&\"east\"|\"west\") (Total ?t)"));
        assertEquals("", slice("(Region \"none\") (Total ?t)"));
        assertEquals("100", slice("(Region ?r) (Year 1) (Total ?t)"));
        assertEquals("110", slice("(Year 1) (Total ?t&~1000)"));
        assertEquals("", slice("(Year 2) (Total ?t&~1000)"));
    }

    @Test
    public void aCubequeryFiltersByAnyPredicate() {
        assertEquals("east 10010", slice("(Region ?x&:(eq ?x \"east\")) (Total ?t)"));
        assertEquals("1100", slice("(Region ?y&:(neq ?y \"east\")) (Total ?t)"));
        assertEquals("11000", slice("(Year ?y&:(> ?y ?lo)) (Total ?t)"));
        assertEquals("1110", slice("(Year ?y&:(> ?hi ?y)) (Total ?t)"));
        assertEquals("1000", slice("(Year ?y&:(> ?y 1)&:(< ?y 3)) (Total ?t)"));
        assertEquals("11000", slice("(Year ?y&:(> (+ ?y 1) (* ?lo 2))) (Total ?t)"));
        assertEquals("10000", slice("(Year ?hi&:(> ?hi 1)) (Total ?t)"));
        assertEquals("110", slice("(Year 1) (Total ?t&:(> ?t 5))"));
        assertEquals("", slice("(Year 1) (Total ?t&:(> ?t 500))"));
    }

    @Test
    public void aQuerysCubequeryFilters() {
        assertEquals(
                "1 0 1 1 0",
                runCube(
                        """
                        (assert (ask (r "west") (lo 1) (hi 3)))
                        (defquery q1 (declare (variables ?p)) (ask (r ?p))
                          (cubequery (S (Region "east") (Total 10010))))
                        (defquery q2 (declare (variables ?p)) (ask (r ?p))
                          (cubequery (S (Region "none") (Total ?t))))
                        (defquery q3 (declare (variables ?p)) (ask)
                          (cubequery (S (Year ?y&:(> ?y ?p)) (Total ?t))))
                        (printout t (length$ (run-query q1 "west")) " "
                          (length$ (run-query q2 "west")) " " (length$ (run-query q3 0)) " "
                          (length$ (run-query q3 2)) " " (length$ (run-query q3 3)) crlf)
                        """));
    }

    // ---- 6.15: a cube many elements use

    @Test
    public void aCubeUsedByManyRulesTakesNewRows() {
        StringBuilder rules = new StringBuilder();
        for (int idx = 0; idx < 12; idx++) {
            rules.append("(defrule r%d (ask) (cubequery (S (Year 2) (Total ?t)))".formatted(idx))
                    .append(" => (printout t ?t \" \"))\n");
        }
        assertEquals(
                "1005 ".repeat(12).strip(),
                runCube(
                        rules
                                + """
                                (assert (sale (region "east") (year 2) (amount 5)))
                                (assert (ask))
                                (fire)
                                """));
    }

    // ---- 6.9: a cube's rows go with their facts

    private static final String SHOW_EAST =
            """
            (defrule east (declare (no-agenda true)) (ask)
              (cubequery (S (Region "east") (Total ?t))) => (printout t ?t " "))
            (assert (ask))
            """;

    @Test
    public void aRetractedRowLeavesTheCubeAtOnce() {
        assertEquals(
                "10010 10011 10016 10015 10010 10017",
                runCube(
                        SHOW_EAST
                                + """
                                (bind ?e (assert (sale (region "east") (year 4) (amount 1))))
                                (bind ?f (assert (sale (region "east") (year 4) (amount 5))))
                                (retract ?e)
                                (modify ?f (amount 7))
                                """));
    }

    @Test
    public void resetEmptiesTheCube() {
        assertEquals(
                "10010 1",
                runCube(
                        SHOW_EAST
                                + """
                                (reset)
                                (assert (ask))
                                (assert (sale (region "east") (year 4) (amount 1)))
                                """));
    }

    @Test
    public void aNoAgendaRulesModificationActionsRunAtOnce() {
        assertEquals(
                "add a|remove a",
                run(
                        """
                        (deftemplate item (slot name))
                        (defrule track (declare (no-agenda true)) (item (name ?n))
                          => (printout t "add " ?n crlf) <<= (printout t "remove " ?n crlf))
                        (bind ?f (assert (item (name a))))
                        (retract ?f)
                        """));
    }

    // ---- 6.16: a change of a cube with another module in focus

    @Test
    public void aCubeChangesWithAnotherModuleInFocus() {
        assertEquals(
                "10010 10011",
                runCube(
                        SHOW_EAST
                                + """
                                (defmodule B)
                                (assert (sale (region "east") (year 4) (amount 1)))
                                """));
    }

    // ---- 1.1: printing a rule runs none of it

    /** What ppdefrule prints of the actions of a rule, and the facts there are afterwards. */
    private static String printedActions(String actions) {
        String out =
                run(
                        "(deftemplate a (slot k) (multislot m))\n(deftemplate b (slot k))\n"
                                + "(defrule r ?f <- (a (k ?k) (m $?m)) => "
                                + actions
                                + ")\n(ppdefrule r)\n(facts)\n");
        String text = out.replaceAll("\\|\\s*", "|");
        return text.substring(text.indexOf("=>|") + 3).replaceAll("\\|\\)\\|;; .*?\\|", " # ");
    }

    @Test
    public void printingARuleRunsNothing() {
        String noFacts = " # f-1 (_initialFact)|for a total of 1";
        for (String action :
                new String[] {
                    "(if (assert (b (k 1))) then (printout t \"pos\" crlf) else (retract ?f))",
                    "(printout t (+ (abs (assert (b (k 1)))) 1) (str-cat \"x y\" ?k) crlf)",
                    "(bind ?z \"two words\")",
                    "(loop-for-count (?i 1 3) (assert (b (k ?i))))",
                    "(do-for-all-facts ((?x a b)) (eq ?x ?f) (retract ?x))",
                    "(modify ?f (k (+ ?k 1)) (m a \"b c\"))",
                    "(assert (b (k (abs ?k))) (b (k \"q\")))",
                }) {
            assertEquals(action + noFacts, printedActions(action));
        }
    }

    // ---- 1.2: ppdefrule prints the rule that was written

    private static final String PRINTED =
            """
            (deftemplate a (slot k) (multislot m))
            (deftemplate b (slot k) (multislot m))
            """;

    private static String printed(String rule) {
        String out = run(PRINTED + rule + "\n(ppdefrule r)\n");
        // without the declaration, whose every property is printed
        return out.replaceAll("  \\(declare .*?\\) \\)\\|", "").replaceAll("\\|;; topology.*", "");
    }

    @Test
    public void aRulePrintsAsWritten() {
        for (String body :
                new String[] {
                    "  (a)|=>|  (printout t \"x\" crlf)",
                    "  (a (k ?k))|  (b (k ?v&:(> (+ ?v 1) ?k)))|=>|  (bind ?z \"two words\")",
                    "  (a (k ?k))|  (b (k ?v&~?k))|=>|  (printout t ?v)",
                    "  (a (k ?v))|  (b (k ?w&:(< ?v ?w)))|=>|  (printout t ?v)",
                    "  ?f <- (a (m $? ?x&p|q $?r))|  (not (b (k ?x)))|=>|  (retract ?f)|<<=|"
                            + "  (printout t \"gone\")",
                }) {
            String rule = "(defrule r \"a \\\"b\\\" c\"|" + body + "|)";
            assertEquals(rule, printed(rule.replace('|', '\n').replace("p\nq", "p|q")));
        }
    }

    @Test
    public void aLongRuleIsLaidOut() {
        assertEquals(
                """
                (defrule r
                  (a (k ?k))
                =>
                  (if (> ?k 1)
                    then
                    (printout t "a text that is long enough to need a line" ?k crlf)
                    else
                    (printout t "another"))
                )\
                """
                        .replace('\n', '|'),
                printed(
                        "(defrule r (a (k ?k)) => (if (> ?k 1) then (printout t \"a text that is"
                                + " long enough to need a line\" ?k crlf) else\n(printout t"
                                + "   \"another\")))"));
    }

    @Test
    public void aPrintedRuleReadsBack() {
        String facts = "(assert (a (k 1) (m x y)))\n(assert (b (k 3)))\n(fire)\n";
        String rule =
                "(defrule r (a (k ?k) (m $? ?x $?)) (b (k ?v&~?k&:(> (+ ?v 1) ?k)))"
                        + " (exists (b)) => (printout t ?k ?x ?v \" \"))";
        String printed = run(PRINTED + rule + "\n(ppdefrule r)\n").replace('|', '\n');
        assertEquals("1x3 1y3", run(PRINTED + rule + facts));
        assertEquals("1x3 1y3", run(PRINTED + printed + "\n" + facts));
    }

    // ---- 2.2: a rule that opens with exists, then a (not (and ...)) or forall

    /** A rule on a and b, with f-2 (b 2), f-3 (a 1), f-4 (b 1), f-5 (b 3), without the first b. */
    private static String withoutTheFirst(String conditions) {
        return run(
                "(deftemplate a (slot x))\n(deftemplate b (slot x))\n(defrule r "
                        + conditions
                        + """
                         => (printout t "r" crlf))
                        (assert (b (x 2)))
                        (assert (a (x 1)))
                        (assert (b (x 1)))
                        (assert (b (x 3)))
                        (fire)
                        (printout t "retract" crlf)
                        (retract 2)
                        (fire)
                        (printout t "the last" crlf)
                        (retract 4)
                        (retract 5)
                        (fire)
                        """);
    }

    @Test
    public void existsKeepsItsTupleWhenTheFirstFactGoes() {
        String fires = "retract|r|the last";
        assertEquals(fires, withoutTheFirst("(exists (b)) (not (and (b (x 2)) (a)))"));
        assertEquals(fires, withoutTheFirst("(exists (b)) (forall (b (x 2)) (a (x 9)))"));
        assertEquals(fires, withoutTheFirst("(multiple (b)) (not (and (b (x 2)) (a)))"));
        // the fact that goes has no part in the group
        assertEquals(
                "r|retract|the last", withoutTheFirst("(exists (b)) (not (and (b (x 9)) (a)))"));
        // the last fact of the exists is also the last of the group: the rule does not fire
        assertEquals(
                "retract|the last", withoutTheFirst("(exists (b)) (not (and (b (x ?x&~2)) (a)))"));
    }

    // ---- 6.6: a test after two patterns of a graph query

    @Test
    public void aGraphQueryTestsItsJoinedPatterns() throws Exception {
        String joined = "(Node (nodeType ?ty) (id ?i)) (Edge (source ?i) (target ?t) (weight ?y)) ";
        assertEquals("2", graphRows(joined + "(test (> ?y 1))"));
        assertEquals("1", graphRows(joined + "(test (> (+ ?y 1) 6))"));
        assertEquals("1", graphRows(joined + "(test (> ?y 1)) (test (neq ?i ?t))"));
        assertEquals("2", graphRows(joined + "(test (eq ?i \"2\")) (Node (id ?t))"));
        assertEquals("1", graphRows(joined + "(Node (id ?t) (weight ?w)) (test (> ?w 2))"));
        assertEquals("3", graphRows(joined + "(test (eq ?p \"n\"))"));
        assertEquals("1", graphRows("(Node (nodeType ?p) (weight ?w)) (test (> ?w 1))"));
    }

    // ---- 4.2: an argument may be a variable or a call for every function

    @Test
    public void everyFunctionReadsVariablesAndCalls() throws Exception {
        Path dir = Files.createTempDirectory("morendo-args");
        Path log = dir.resolve("log.txt");
        Path facts = dir.resolve("facts.clp");
        try {
            Files.writeString(facts, "(viabuild (n 1))\n(viabuild (n 2))\n");
            String folder = dir.toString().replace("\\", "/");
            assertEquals(
                    "t2 done|TRUE 3|yes r4",
                    run(
                            """
                            (defglobal ?*log* = f1)
                            (open "%s/log.txt" f1 "w")
                            (bind ?r f1)
                            (printout ?*log* "one" crlf)
                            (printout ?r "two" crlf)
                            (printout (sym-cat f 1) "three" crlf)
                            (bind ?s "(deftemplate viabuild (slot n))")
                            (build ?s)
                            (assert (viabuild (n 7)))
                            (defrule r (viabuild (n 7)) =>
                              (bind ?out f1) (printout ?out "four" crlf)
                              (bind ?text "(deftemplate t2 (slot n))") (build ?text)
                              (printout t (if (assert (t2 (n 1))) then "t2 ") "done" crlf))
                            (fire)
                            (close f1)
                            (bind ?ok (load-facts (str-cat "%s/" "facts.clp")))
                            (printout t ?ok " " (length$ (find-all-facts ((?v viabuild)) TRUE))
                              crlf)
                            (bind ?name r)
                            (undefrule ?name)
                            (defrule r4 (viabuild (n 7)) => (printout t "yes "))
                            (bind ?module MAIN)
                            (set-focus ?module)
                            (fire)
                            (printout t (sym-cat r 4) crlf)
                            """
                                    .formatted(folder, folder)));
            assertEquals(
                    "one|two|three|four", Files.readString(log).strip().replaceAll("\\R", "|"));
        } finally {
            Files.deleteIfExists(log);
            Files.deleteIfExists(facts);
            Files.deleteIfExists(dir);
        }
    }

    @Test
    public void aVariableBoundAnewIsReadWithItsNewValue() {
        assertEquals(
                "new",
                run(
                        """
                        (deftemplate a (slot x))
                        (defrule r (a (x ?x)) =>
                          (bind ?x "(deftemplate made (slot n))") (build ?x)
                          (if (assert (made (n 1))) then (printout t "new" crlf)))
                        (assert (a (x "(deftemplate other (slot n))")))
                        (fire)
                        """));
    }

    // ---- 1.3: a malformed effective-date or expiration-date

    private static String dated(String declaration) {
        return run(
                "(deftemplate a (slot x))\n(defrule r (declare "
                        + declaration
                        + ") (a) => (printout t \"r\" crlf))\n(assert (a (x 1)))\n(fire)\n");
    }

    @Test
    public void aRulesDatesAreChecked() {
        assertEquals("r", dated("(effective-date \"01/02/2020 00:00\")"));
        assertEquals("r", dated("(effective-date \"1/2/2020 7:05\")"));
        assertEquals("r", dated("(effective-date \"2020-02-03\")"));
        assertEquals("r", dated("(expiration-date \"2099-02-03T10:00:00Z\")"));
        assertEquals("", dated("(effective-date \"2099-02-03\")"));
        assertEquals("", dated("(expiration-date \"02/29/2020 23:59\")"));
        for (String date :
                new String[] {
                    "02/30/2099 00:00",
                    "13/45/2099 00:00",
                    "01/02/2099 24:30",
                    "01/02/2099",
                    "01/02/2099 00:00 x",
                    "soon",
                }) {
            for (String property : new String[] {"effective-date", "expiration-date"}) {
                String text =
                        assertThrows(
                                        RuntimeException.class,
                                        () -> dated("(" + property + " \"" + date + "\")"))
                                .getMessage();
                assertTrue(
                        text.contains("rule r: " + property + " \"" + date + "\" is not a date"),
                        text);
            }
        }
    }

    // ---- 6.12: a temporal fact asserted again with another window

    @Test
    public void aTemporalFactTakesItsNewWindow() {
        String setUp =
                """
                (deftemplate evt (slot a))
                (deftemplate go (slot n))
                (defrule ta (declare (temporal-activation TRUE)) (evt (a ?x)) (go)
                  => (printout t "fired " ?x crlf))
                (defrule seen (evt (a ?x)) => (printout t "seen " ?x crlf))
                """;
        String first = "(assert-temporal (evt (effective-time 0) (expiration-time 1) (a 1)))\n";
        String later =
                "(assert-temporal (evt (effective-time 0) (expiration-time 4102444800000) (a"
                        + " 1)))\n";
        String end = "(assert (go (n 1)))\n(fire)\n(printout t (fact-existp 2) crlf)\n";
        // the first window is over: the rule drops the fact
        assertEquals("seen 1|FALSE", run(setUp + first + "(fire)\n" + end));
        assertEquals(
                "seen 1|seen 1|fired 1|TRUE",
                run(setUp + first + "(fire)\n" + later + "(fire)\n" + end));
        // the same window again changes nothing
        assertEquals(
                "seen 1|fired 1|TRUE", run(setUp + later + "(fire)\n" + later + "(fire)\n" + end));
        // no limit after all
        assertEquals(
                "seen 1|seen 1|fired 1|TRUE",
                run(setUp + first + "(fire)\n(assert (evt (a 1)))\n(fire)\n" + end));
        // a fact without a limit keeps none
        assertEquals(
                "seen 1|fired 1|TRUE",
                run(setUp + "(assert (evt (a 1)))\n(fire)\n" + first + "(fire)\n" + end));
        // it keeps its id
        assertEquals(
                "2 2",
                run(
                        "(deftemplate evt (slot a))\n(bind ?a "
                                + first.strip()
                                + ")\n(bind ?b "
                                + later.strip()
                                + ")\n(printout t ?a \" \" ?b crlf)\n"));
    }

    // ---- 2.4: a fact finds the tuples it joins without reading the whole memory

    @Test
    public void joinsDoNotScanTheirMemories() {
        int count = 20000;
        StringBuilder text =
                new StringBuilder(
                        """
                        (deftemplate a (slot x) (slot y))
                        (deftemplate b (slot x) (slot y))
                        (defrule same (a (x ?x)) (b (x ?x)) =>)
                        (defrule no (a (x ?x)) (not (b (x ?x))) =>)
                        (defrule no-pred (a (x ?x) (y ?y)) (not (b (x ?x) (y ?z&:(>= ?z ?y)))) =>)
                        (defrule some (a (x ?x)) (exists (b (x ?x))) =>)
                        """);
        for (String template : new String[] {"a", "b"}) {
            for (int i = 0; i < count; i++) {
                text.append("(assert (" + template + " (x " + i + ") (y 1)))\n");
            }
        }
        // the last b goes: its a is left to the two nots
        text.append("(retract " + (2 * count + 1) + ")\n");
        Rete engine = new Rete();
        try {
            // about 30 seconds when every fact read all the tuples, a fraction of one now
            assertTimeout(
                    Duration.ofSeconds(12),
                    () ->
                            engine.loadRuleset(
                                    new ByteArrayInputStream(
                                            text.toString().getBytes(StandardCharsets.UTF_8))));
            assertEquals(2 * (count - 1) + 2, engine.getCurrentFocus().getActivationCount());
        } finally {
            engine.close();
        }
    }

    // ---- 1.4: (slot ~TRUE)

    @Test
    public void aSlotThatIsNotTrue() {
        assertEquals(
                "not-true FALSE|not-false TRUE|not-true nil|not-false nil|multi|query 2",
                run(
                        """
                        (deftemplate a (slot x) (slot id))
                        (deftemplate m (multislot l))
                        (defrule nt (a (id ?i) (x ~TRUE)) (a (id ?i) (x ?x))
                          => (printout t "not-true " ?x crlf))
                        (defrule nf (a (id ?i) (x ~FALSE)) (a (id ?i) (x ?x))
                          => (printout t "not-false " ?x crlf))
                        (defrule ml (m (l ~true b)) => (printout t "multi" crlf))
                        (defquery q (declare (variables ?d)) (a (id ~?d) (x ~TRUE)))
                        (assert (a (id 1) (x FALSE)))
                        (fire)
                        (assert (a (id 2) (x TRUE)))
                        (fire)
                        (assert (a (id 3)))
                        (fire)
                        (assert (m (l TRUE b)))
                        (assert (m (l a b)))
                        (fire)
                        (bind ?r (run-query q 0))
                        (printout t "query " (length$ ?r) crlf)
                        """));
    }

    // ---- 1.5: CLIPS forms that did not parse

    @Test
    public void templatesAsInClips() {
        assertEquals(
                "(deftemplate doc \"a \\\"comment\\\"\"|   (slot a))|no stop|f-1 (_initialFact)|f-2"
                        + " (stop)|for a total of 2|stop|no stop",
                run("""
                (deftemplate doc "a \\"comment\\"" (slot a))
                (ppdeftemplate doc)
                (deftemplate stop)
                (defrule s (stop) => (printout t "stop" crlf))
                (defrule ns (not (stop)) => (printout t "no stop" crlf))
                (deffacts empty)
                (reset)
                (fire)
                (assert (stop))
                (assert (stop))
                (facts)
                (fire)
                (retract 2)
                (fire)
                """)
                        .replace("\r", ""));
        assertEquals(
                "f-1 (_initialFact)|f-2 (a (a nil) (b 0) (c \"\") (d 5) (e 0.0) )|for a total of 2",
                run(
                        """
                        (deftemplate a (slot a (type SYMBOL STRING)) (slot b (type FLOAT INTEGER))
                          (slot c (type INTEGER STRING)) (slot d (default 5) (type INTEGER))
                          (slot e (type FLOAT DOUBLE)))
                        (assert (a))
                        (facts)
                        """));
    }

    @Test
    public void salienceAndDefglobalAsInClips() {
        assertEquals(
                "205 high: f-1|-7 low: f-1|for a total of 2|5",
                run(
                        """
                        (defglobal MAIN ?*x* = 5)
                        (defrule low (declare (salience (- 3 10))) =>)
                        (defrule high (declare (salience (+ ?*x* 200))) =>)
                        (agenda)
                        (printout t ?*x* crlf)
                        """));
        for (String wrong :
                new String[] {
                    "(defrule r (declare (salience abc)) =>)",
                    "(defrule r (declare (salience 1.5)) =>)",
                    "(defrule r (declare (salience 99999999999)) =>)",
                    "(defglobal NOPE ?*x* = 5)"
                }) {
            String text = run(wrong + "\n");
            assertTrue(
                    text.contains("salience takes an integer") || text.contains("no module"), text);
        }
    }

    @Test
    public void reservedWordsAreNamesAndValues() {
        StringBuilder text =
                new StringBuilder(
                        "(deftemplate a (slot x) (multislot l))\n(assert (a (x only)))\n");
        String[] words = {
            "and",
            "or",
            "not",
            "exists",
            "only",
            "no-loop",
            "<",
            "<=",
            "!=",
            "=",
            ">",
            "**",
            "eq",
            "multiple",
            "forall",
            "test",
            "temporal",
            "declare",
            "salience",
            "deftemplate",
            "slot",
            "assert",
            "bind",
            "type",
            "logical",
            "command"
        };
        for (String word : words) {
            text.append("(assert (a (x " + word + ") (l 1 " + word + ")))\n");
            if (Character.isLetter(word.charAt(0))) {
                text.append("(defrule " + word + " (a (x " + word + ") (l $? " + word + "))\n");
                text.append("  (not (a (x ~" + word + ") (l " + word + "|zz)))\n");
                text.append("  => (printout t " + word + " \" \"))\n(fire)\n");
                text.append("(undefrule " + word + ")\n");
            }
        }
        text.append("(printout t (length$ (find-all-facts ((?f a)) (= (length$ ?f:l) 2))))\n");
        StringBuilder expected = new StringBuilder();
        for (String word : words) {
            if (Character.isLetter(word.charAt(0))) {
                expected.append(word).append(' ');
            }
        }
        assertEquals(expected + "" + words.length, run(text.toString()));
    }

    @Test
    public void attributeWordsNameTemplatesAndFunctions() {
        assertEquals(
                "command stop 5",
                run(
                        """
                        (deftemplate command (slot type) (slot default))
                        (deftemplate type (slot name))
                        (deffunction default (?x) (+ ?x 1))
                        (defrule r ?f <- (command (type ?t&~go)) (type (name ?t))
                          (not (type (name go))) (exists (type))
                          => (printout t "command " ?t " " (default 4) crlf))
                        (assert (command (type stop)))
                        (assert (type (name stop)))
                        (fire)
                        """));
    }

    @Test
    public void wordsTakeTheCharactersOfClips() {
        assertEquals(
                "f-2 (a (x x+y) (l 5 -5 0.5 a! b#c d%e f,g [h] don't i=j k->l m?n #1 {z} x?y) )"
                        + "|x+y 14 5|3 6",
                run("""
                (deftemplate a (slot x) (multislot l))
                (assert (a (x x+y) (l +5 -5 +.5 a! b#c d%e f,g [h] don't i=j k->l m?n #1
                  {z} x?y)))
                (facts)
                (defrule v (a (x ?a.b) (l ?n! $?r#s)) =>
                  (printout t ?a.b " " (length$ $?r#s) " " ?n! crlf))
                (fire)
                (bind ?x 2)
                (defglobal ?*g* =3)
                (printout t ?*g* " " (*?x 3) crlf)
                """)
                        .replace("f-1 (_initialFact)|", "")
                        .replace("|for a total of 2", ""));
    }

    // ---- 3.7: the system's line ends, not always a carriage return and a line feed

    @Test
    public void linesEndAsTheSystemEndsThem() {
        String out =
                run(
                        """
                        (deftemplate a (slot x))
                        (defrule r (a) =>)
                        (rules)
                        (ppdeftemplate a)
                        (watch rules)
                        (watch activations)
                        (assert (a (x 1)))
                        (fire)
                        (assert (a (x 2)))
                        (fire 1)
                        (usage between)
                        """);
        assertTrue(out.contains("(deftemplate a|") && out.contains("fire: "), out);
        assertEquals(-1, out.indexOf('\r'), out);
    }

    // ---- 1.6: a syntax error loses the broken expression, not the rest of the file

    @Test
    public void batchGoesOnAfterASyntaxError() throws Exception {
        String rest =
                """

                (defrule three (a (x ?x)) => (printout t "three " ?x crlf))
                (assert (a (x 1)))
                (fire)
                """;
        for (String broken :
                new String[] {
                    "(defrule two (a (x ?x&)) => (printout t \"two\" crlf))",
                    "(defrule two (a (x 1) => (printout t \"two\" crlf))", // ) missing
                    "(defrule two (a (x 1)) => (printout t \"two\" crlf)",
                    "(defrule two (a (x \u00a7 1)) => (printout t \"two\" crlf))", // no token
                    "(defrule (((] )",
                    "(deftemplate",
                    "\u00a7",
                    "(+ 1 1e999999999999)"
                }) {
            Path file = Files.createTempFile("morendo", ".clp");
            Rete engine = new Rete();
            try {
                StringWriter out = new StringWriter();
                engine.addPrintWriter("test", out);
                String start =
                        "(deftemplate a (slot x))\n(defrule one (a) => (printout t one crlf))\n";
                Files.writeString(file, start + broken + rest);
                assertFalse(engine.loadRuleset(file.toString()), broken);
                String text = out.toString();
                assertTrue(text.contains("one") && text.contains("three 1"), broken + ": " + text);
                assertFalse(text.contains("two" + System.lineSeparator()), broken + ": " + text);
                Files.writeString(file, "(printout t \"fine\" crlf)");
                assertTrue(engine.loadRuleset(file.toString()));
                Files.delete(file);
                assertFalse(engine.loadRuleset(file.toString()));
            } finally {
                engine.close();
                Files.deleteIfExists(file);
            }
        }
    }

    // ---- 7.3: a stream channel goes on behind a broken expression, with nothing lost or cut

    @Test
    public void streamChannelGoesOnBehindABrokenExpression() throws Exception {
        StringBuilder text = new StringBuilder("(deffunction hit (?n) (printout t ?n \" \"))\n");
        text.append("(defrule bad (& ) =>\n");
        for (int i = 0; i < 300; i++) {
            text.append("  (if (eq 1 2) then (printout t \"DELETED ").append(i).append("\"))\n");
        }
        text.append(")\n(hit 1)\n(hit &) \" (hit 9)\" (hit (+ 1 1)) (hit (assert)) (hit 3)\n");
        text.append("(printout t end)");
        Rete engine = new Rete();
        try {
            StreamChannel channel =
                    engine.getMessageRouter()
                            .openChannel("bugs03-broken", new StringReader(text.toString()));
            StringBuilder printed = new StringBuilder();
            List<String> errors = new ArrayList<>();
            long deadline = System.currentTimeMillis() + 10_000;
            while (!printed.toString().contains("end") && System.currentTimeMillis() < deadline) {
                List<MessageEvent> events = new ArrayList<>();
                channel.fillEventList(events);
                for (MessageEvent event : events) {
                    if (event.getType() == MessageEvent.Type.ENGINE) {
                        printed.append(event.getMessage());
                    } else if (event.getType() == MessageEvent.Type.PARSE_ERROR) {
                        errors.add(String.valueOf(event.getMessage()));
                    }
                }
                Thread.sleep(5);
            }
            assertEquals("1 2 3 end", printed.toString());
            assertEquals(3, errors.size(), errors.toString());
        } finally {
            engine.close();
        }
    }

    @Test
    public void streamChannelTakesNewInputWhileItSkips() throws Exception {
        Rete engine = new Rete();
        try (PipedWriter input = new PipedWriter();
                PipedReader reader = new PipedReader(input)) {
            StreamChannel channel =
                    engine.getMessageRouter().openChannel("bugs03-again", (Reader) reader);
            input.write("(defrule r (a (x >> (b\n");
            input.flush();
            awaitEvent(channel, MessageEvent.Type.PARSE_ERROR);
            channel.init(new StringReader("(+ 1 2)\n"));
            assertEquals("3", awaitEvent(channel, MessageEvent.Type.RESULT));
        } finally {
            engine.close();
        }
    }

    // ---- 2.3: a fact on both sides of a forall or a not/and doesn't fire the rule again

    @Test
    public void aFactOnBothSidesOfAForallFiresNothing() {
        String templates = "(deftemplate b (slot x))\n(deftemplate c (slot y))\n";
        assertEquals(
                "r",
                run(
                        templates
                                + """
                                (defrule r (forall (b) (b)) => (printout t "r" crlf))
                                (fire)
                                (assert (b (x 1)))
                                (fire)
                                (assert (b (x 2)))
                                (fire)
                                (retract 2)
                                (fire)
                                """));
        assertEquals(
                "r|r",
                run(
                        templates
                                + """
                                (defrule r (not (and (c) (not (c (y 1))))) => (printout t "r" crlf))
                                (fire)
                                (assert (c (y 1)))
                                (fire)
                                (assert (c (y 2)))
                                (fire)
                                (retract 3)
                                (fire)
                                (retract 2)
                                (fire)
                                (assert (c (y 2)))
                                (fire)
                                (assert (c (y 1)))
                                (fire)
                                """));
    }

    // ---- 2.5: nor do joins with a predicate or a not-equal test

    @Test
    public void joinsWithOtherTestsDoNotScanTheirMemories() {
        int count = 20000;
        StringBuilder text =
                new StringBuilder(
                        """
                        (deftemplate a (slot x) (slot y))
                        (deftemplate b (slot x) (slot y))
                        (defrule pred (a (x ?x) (y ?y)) (b (x ?x) (y ?z&:(> ?z ?y))) =>)
                        (defrule other (a (x ?x) (y ?y)) (b (x ?x) (y ~?y)) =>)
                        (defrule no-other (a (x ?x) (y ?y)) (not (b (x ?x) (y ~?y))) =>)
                        """);
        // the second half of the b's finds its a's there, the first half is there first
        for (int i = 0; i < count / 2; i++) {
            text.append("(assert (b (x " + i + ") (y 2)))\n");
        }
        for (int i = 0; i < count; i++) {
            text.append("(assert (a (x " + i + ") (y 1)))\n");
        }
        for (int i = count / 2; i < count; i++) {
            text.append("(assert (b (x " + i + ") (y 2)))\n");
        }
        // the last b goes, and an a: the not is left with one match
        text.append("(retract " + (2 * count + 1) + ")\n(retract " + (count / 2 + 2) + ")\n");
        Rete engine = new Rete();
        try {
            // about 30 seconds when every fact read all the tuples, a fraction of one now
            assertTimeout(
                    Duration.ofSeconds(12),
                    () ->
                            engine.loadRuleset(
                                    new ByteArrayInputStream(
                                            text.toString().getBytes(StandardCharsets.UTF_8))));
            assertEquals(2 * (count - 2) + 1, engine.getCurrentFocus().getActivationCount());
        } finally {
            engine.close();
        }
    }

    // ---- 3.1: a long chain of no-agenda firings doesn't nest without end

    @Test
    public void aLongChainOfNoAgendaFirings() throws Exception {
        StringBuilder result = new StringBuilder();
        // a small stack, whatever the machine's default
        Thread thread =
                new Thread(
                        null,
                        () ->
                                result.append(
                                        run(
                                                """
                                                (deftemplate n (slot v))
                                                (defglobal ?*after* = 0)
                                                (defrule count (declare (no-agenda true))
                                                  ?f <- (n (v ?v&:(< ?v 20000)))
                                                  => (modify ?f (v (+ ?v 1)))
                                                     (bind ?*after* (+ ?*after* 1)))
                                                (defrule done (declare (no-agenda true))
                                                  (n (v 20000)) => (printout t "done" crlf))
                                                (assert (n (v 0)))
                                                (printout t ?*after* crlf)
                                                """)),
                        "small-stack",
                        512 * 1024);
        thread.start();
        thread.join(60_000);
        assertEquals("done|20000", result.toString());
        // a short one is fired in the middle of the actions, as before
        assertEquals(
                "before|chained|after",
                run(
                        """
                        (deftemplate n (slot v))
                        (defrule one (declare (no-agenda true)) (n (v 1))
                          => (printout t "before" crlf) (assert (n (v 2))) (printout t "after" crlf))
                        (defrule two (declare (no-agenda true)) (n (v 2))
                          => (printout t "chained" crlf))
                        (assert (n (v 1)))
                        """));
    }

    // ---- 3.2: a single-field slot holds one value

    @Test
    public void aSingleFieldSlotHoldsOneValue() {
        String setUp =
                """
                (deftemplate s (slot a) (multislot m))
                (assert (s (a 0) (m 1 2)))
                (bind ?l (create$ 1 2))
                """;
        String holds = "slot a of s holds one value: a list needs a multislot";
        for (String wrong :
                new String[] {
                    "(assert (s (a 1 2)))",
                    "(assert (s (a ?l)))",
                    "(assert (s (a (create$ 1 2))))",
                    "(assert (s (a ?l 3)))",
                    "(assert-temporal (s (a 1 2)))",
                    "(modify 2 (a 1 2))",
                    "(modify 2 (a ?l))",
                    "(duplicate 2 (a 1 2))",
                    "(deffacts d (s (a 1 2)))"
                }) {
            assertEquals(
                    holds,
                    assertThrows(RuntimeException.class, () -> run(setUp + wrong)).getMessage());
        }
        for (String wrong :
                new String[] {
                    "(assert (s (a 1) (a 2)))",
                    "(assert-temporal (s (a 1) (a 2)))",
                    "(modify 2 (a 1) (a 2))",
                    "(duplicate 2 (a 1) (a 2))"
                }) {
            assertEquals(
                    "slot a of s is given twice",
                    assertThrows(RuntimeException.class, () -> run(setUp + wrong)).getMessage());
        }
    }

    // ---- 3.8: assert-temporal evaluates a multislot's values and keeps a list

    @Test
    public void assertTemporalTakesMultislots() {
        assertEquals(
                "0: |1: x|3: 4 2 5|3: 1 1 2|1: 4|3: 7 8 9",
                run(
                        """
                        (deftemplate e (slot n) (multislot m))
                        (deftemplate go (slot v) (multislot l))
                        (bind ?x 4)
                        (bind ?l (create$ 1 2))
                        (defrule show (declare (no-agenda true)) (e (m $?m))
                          => (printout t (length$ ?m) ": " (implode$ ?m) crlf))
                        (defrule r (go (v ?v) (l $?l)) => (assert-temporal (e (n 6) (m ?v $?l))))
                        (assert-temporal (e (n 1) (m)))
                        (assert-temporal (e (n 2) (m x)))
                        (assert-temporal (e (n 3) (m ?x 2 (+ 1 ?x))))
                        (assert-temporal (e (n 4) (m 1 ?l)))
                        (assert-temporal (e (n) (m ?x)))
                        (assert (go (v 7) (l 8 9)))
                        (fire)
                        """));
    }

    // ---- 3.3: (return) in a rule ends the focus of its module

    @Test
    public void returnEndsTheFocus() {
        String modules =
                """
                (defmodule B)
                (defmodule C)
                (set-focus MAIN)
                (clear-focus-stack)
                (defrule MAIN::m => (printout t "m "))
                (defrule B::b1 => (printout t "b1 "))
                (defrule C::c1 => (printout t "c1 "))
                (deffunction f () (return 3))
                """;
        String ret = "(defrule B::ret (declare (salience 200)) => (printout t \"ret \") ";
        String fire = "(focus B)\n(fire)\n(printout t \"/ \")\n(focus B)\n(fire)\n";
        assertEquals("ret m / b1", run(modules + ret + "(return) (printout t no))\n" + fire));
        // in a loop too, but not in a function the rule calls
        assertEquals(
                "ret m / b1",
                run(modules + ret + "(loop-for-count 3 (return)) (printout t no))\n" + fire));
        assertEquals("ret 3 b1 m /", run(modules + ret + "(printout t (f) \" \"))\n" + fire));
        // the rule's module goes, not the one its action focused
        assertEquals("ret c1 m / b1", run(modules + ret + "(focus C) (return))\n" + fire));
        // nothing below: the next activation fires
        assertEquals(
                "ret m",
                run(
                        modules
                                + "(defrule MAIN::ret (declare (salience 200)) => (printout t \"ret"
                                + " \") (return))\n"
                                + "(fire)\n"));
    }

    // ---- 3.5: (undefrule *) and its like take everything of the module

    @Test
    public void undefTakesAStar() {
        assertEquals(
                "b|for a total of 1|0|(deftemplate y)|fine",
                run("""
                (deftemplate x (slot v))
                (deftemplate y)
                (defrule MAIN::a1 (x (v 1)|(v 2)) =>)
                (defrule MAIN::a2 (or (x) (y)) => (printout t "no" crlf))
                (deffacts d (x (v 3)))
                (defmodule B)
                (defrule B::b =>)
                (set-focus MAIN)
                (assert (y))
                """
                                        .replace("(v 1)|(v 2)", "(v 1|2)")
                                + """
                                (if (and (undefrule *) (undeffacts *)) then
                                  (set-focus B) (rules) (set-focus MAIN))
                                (fire)
                                (reset)
                                (assert (y))
                                (printout t (length$ (find-all-facts ((?f x)) TRUE)) crlf)
                                (undeftemplate *)
                                (ppdeftemplate y)
                                (deftemplate x (slot w))
                                (if (undefrule *) then (printout t "fine" crlf))
                                """)
                        .replaceAll(" \"\" salience[^|]*", ""));
        // the rule that keeps a cube stays
        Rete engine = new Rete();
        try {
            engine.addPrintWriter("out", new StringWriter());
            engine.loadRuleset(
                    new ByteArrayInputStream(
                            (CUBE + "(undefrule *)").getBytes(StandardCharsets.UTF_8)));
            assertEquals(1, engine.getCurrentFocus().getRuleCount());
        } finally {
            engine.close();
        }
    }

    // ---- 3.6: a message is a line of its own

    @Test
    public void messagesEndTheirLine() {
        assertEquals(
                "modify: f-2 does not exist|next",
                run(
                        """
                        (deftemplate a (slot x))
                        (assert (a (x 1)))
                        (defrule r ?f <- (a) => (retract ?f) (modify ?f (x 2)) (printout t "next"))
                        (fire)
                        """));
    }

    // ---- 4.3: member$ and delete-member$ take a sequence of values

    @Test
    public void memberAndDeleteMemberTakeAList() {
        assertEquals(
                "(1 2) 2 (2 3) FALSE 2 (1 2) FALSE|(b) (c) () (a b) (a) () (a b c)",
                run(
                        """
                        (bind ?l (create$ a b c))
                        (printout t (member$ (create$ a b) ?l) " " (member$ (create$ b) ?l) " "
                          (member$ (create$ b c) ?l) " " (member$ (create$ a c) ?l) " "
                          (member$ b ?l) " " (member$ (create$ a a) (create$ a a a)) " "
                          (member$ "a" ?l) crlf)
                        (printout t (delete-member$ (create$ b a b) (create$ a b)) " "
                          (delete-member$ (create$ a b a b c) a b) " "
                          (delete-member$ (create$ a b a b c) (create$ a b) c) " "
                          (delete-member$ (create$ a b) (create$)) " "
                          (delete-member$ (create$ a a a) (create$ a a)) " "
                          (delete-member$ (create$ a b a a b b) (create$ a b)) " "
                          (delete-member$ ?l z "a") crlf)
                        """));
    }

    // ---- 4.5: format follows C's printf and refuses what is wrong

    private static String format(String arguments) {
        return run("(printout t \"[\" (format nil " + arguments + ") \"]\" crlf)\n");
    }

    @Test
    public void formatFollowsC() {
        assertEquals("[5 18446744073709551615]", format("\"%u %u\" 5 -1"));
        assertEquals("[100000000000000000000]", format("\"%d\" 1e20"));
        assertEquals("[42   |+5|005|     005]", format("\"%-05d|%+ d|%.3d|%8.3d\" 42 5 5 5"));
        assertEquals("[ff|0xff|010|0x00ff]", format("\"%+x|%#x|%#o|%#06x\" 255 255 8 255"));
        assertEquals("[   ab|a|3]", format("\"%05s|%-s|%-d\" ab a 3"));
        // the double nearest to the number, a tie to the even digit, whatever the locale
        Locale locale = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            assertEquals(
                    "[1.00 0.12 2 -0.5]", format("\"%.2f %.2f %.0f %.1f\" 1.005 0.125 2.5 -0.5"));
            assertEquals("[1.23e+04 1.5e-07 0]", format("\"%.2e %g %g\" 12345 0.00000015 0"));
        } finally {
            Locale.setDefault(locale);
        }
        assertEquals("[\t50%]", format("\"%t%d%%\" 50"));
        // a string that holds a number is one, as in arithmetic
        assertEquals("[12]", format("\"%d\" \"12\""));
        for (String wrong :
                new String[] {
                    "\"%d\" abc", "\"%f\" \"\"", "\"%x\" TRUE", "\"%g\" nil", "\"%z\" 5",
                            "\"100%\"",
                    "\"%5\"", "\"%ld\" 5", "\"%d\"", "\"%d\" 1 2", "\"x\" 1", "\"%99999999d\" 1"
                }) {
            assertThrows(RuntimeException.class, () -> format(wrong), wrong);
        }
    }

    // ---- 4.6: arithmetic, eval, string-to-field and slot references as in CLIPS

    @Test
    public void arithmeticFollowsClips() {
        assertEquals(
                "3 -3 4 1 -1 2|3 1.0 1.0 1|TRUE FALSE TRUE",
                run(
                        """
                        (printout t (round 2.5) " " (round -2.5) " " (round 3.5) " " (round 0.5) " "
                          (round -0.5) " " (round 2.4) crlf)
                        (printout t (div 7 2) " " (mod 1 2.5) " " (mod 7.0 2) " " (mod 7 2) crlf)
                        (printout t (evenp 2) " " (oddp 2) " " (oddp -3) crlf)
                        """));
        for (String wrong :
                new String[] {
                    "(div 1 0)", "(div 7 0.5)", "(div a 2)", "(div 5)", "(evenp 2.0)", "(oddp 2.5)"
                }) {
            assertThrows(RuntimeException.class, () -> run("(printout t " + wrong + ")"), wrong);
        }
    }

    @Test
    public void theOtherTrigonometricFunctions() {
        assertEquals(
                "1.0 1.850816 1.188395 0.642093|0.648054 0.850918 1.313035|"
                        + "1.047198 0.523599 0.463648 1.570796|0.881374 1.316958 0.549306|"
                        + "1.316958 0.481212 0.549306|0.463648 1.570796 57.295780 100.0 90.0",
                run(
                        """
                        (deffunction p (?x) (format nil "%.6f" ?x))
                        (printout t (sec 0) " " (p (sec 1)) " " (p (csc 1)) " " (p (cot 1)) crlf)
                        (printout t (p (sech 1)) " " (p (csch 1)) " " (p (coth 1)) crlf)
                        (printout t (p (asec 2)) " " (p (acsc 2)) " " (p (acot 2)) " " (p (acot 0))
                          crlf)
                        (printout t (p (asinh 1)) " " (p (acosh 2)) " " (p (atanh 0.5)) crlf)
                        (printout t (p (asech 0.5)) " " (p (acsch 2)) " " (p (acoth 2)) crlf)
                        (printout t (p (atan2 1 2)) " " (p (deg-rad 90)) " " (p (rad-deg 1)) " "
                          (deg-grad 90) " " (grad-deg 100) crlf)
                        """));
        for (String wrong :
                new String[] {
                    "(csc 0)",
                    "(cot (pi))",
                    "(asec 0.5)",
                    "(acoth 1)",
                    "(atanh 1)",
                    "(acosh 0)",
                    "(atan2 0 0)",
                    "(atan2 1)",
                    "(sec)"
                }) {
            assertThrows(RuntimeException.class, () -> run("(printout t " + wrong + ")"), wrong);
        }
    }

    @Test
    public void evalOfAConstantOrAVariable() {
        assertEquals(
                "abc 1 -5 1.5 a b TRUE nil 3|[7] [(a b)]|EOF EOF a",
                run(
                        """
                        (defglobal ?*g* = 7)
                        (bind ?l (create$ a b))
                        (printout t (eval "abc") " " (eval "1") " " (eval "-5") " " (eval "1.5") " "
                          (eval "\\"a b\\"") " " (eval "TRUE") " " (eval "nil") " " (eval "(+ 1 2)")
                          crlf)
                        (printout t "[" (eval "?*g*") "] [" (eval "?l") "]" crlf)
                        (printout t (string-to-field "") " " (string-to-field "  ") " "
                          (string-to-field "a b") crlf)
                        """));
        assertThrows(RuntimeException.class, () -> run("(eval \"a b\")"));
        assertThrows(RuntimeException.class, () -> run("(eval \"?unbound\")"));
    }

    @Test
    public void referenceToAnUnknownSlotIsAnError() {
        String facts = "(deftemplate a (slot x))\n(assert (a (x 1)))\n";
        assertEquals("TRUE", run(facts + "(printout t (any-factp ((?f a)) (eq ?f:x 1)))"));
        assertThrows(
                RuntimeException.class,
                () -> run(facts + "(printout t (any-factp ((?f a)) (eq ?f:zz 1)))"));
        assertThrows(
                RuntimeException.class, () -> run(facts + "(printout t (fact-slot-value 2 zz))"));
        assertEquals("FALSE", run(facts + "(printout t (fact-slot-value 99 x))"));
    }

    // ---- 3.9: a deffacts uses the templates of its facts

    @Test
    public void templateOfADeffactsIsInUse() {
        assertEquals(
                "Cannot undefine deftemplate a while it is in use.|FALSE|"
                        + "Cannot redefine deftemplate a while it is in use.|1|TRUE",
                run(
                        """
                        (deftemplate a (slot x))
                        (deftemplate b (slot y))
                        (deffacts d (a (x 1)))
                        (printout t (undeftemplate a) crlf)
                        (undeftemplate *)
                        (deftemplate a (slot z))
                        (reset)
                        (do-for-all-facts ((?f a)) TRUE (printout t ?f:x crlf))
                        (undeffacts d)
                        (reset)
                        (printout t (undeftemplate a) crlf)
                        """));
    }

    // ---- 4.8: read skips blank lines

    @Test
    public void readSkipsBlankLines(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("in.txt");
        Files.writeString(file, "\n  \na b\n\n\"\"\n5\n\n");
        assertEquals(
                "a|[]|5|EOF|EOF",
                run(
                        "(open \""
                                + file.toString().replace('\\', '/')
                                + "\" in \"r\")\n"
                                + """
                                (printout t (read in) crlf "[" (read in) "]" crlf (read in) crlf)
                                (printout t (read in) crlf (read in) crlf)
                                (close in)
                                """));
    }

    // ---- 4.9: string-to-field and explode$ split a text as the parser does

    @Test
    public void fieldsEndWhereClipsEndsThem() {
        assertEquals(
                "4 (( a b ))|(a & b | c ~ d)|(a)|(a <b)|(55.0 | x)|(a \"b c\" d)|( a ~ EOF",
                run(
                        """
                        (printout t (length$ (explode$ "(a b)")) " " (explode$ "(a b)") crlf)
                        (printout t (explode$ "a&b|c ~d") crlf (explode$ "a;b c") crlf)
                        (printout t (explode$ "a<b") crlf (explode$ "55.|x") crlf)
                        (printout t (explode$ "a\\"b c\\"d") crlf)
                        (printout t (string-to-field "(a") " " (string-to-field "a(b") " "
                          (string-to-field "~b") " " (string-to-field ";; b") crlf)
                        """));
    }

    // ---- 4.7: (bind ?x) takes the value away

    @Test
    public void bindWithoutAValueUnbinds() {
        assertEquals(
                "FALSE|FALSE|5|5|2 FALSE|1 7 1|(1 2) ()",
                run(
                        """
                        (defglobal ?*g* = (+ 2 3))
                        (deftemplate a (slot x))
                        (bind ?x 3)
                        (printout t (bind ?x) crlf (bind ?never) crlf)
                        (bind ?*g* 9)
                        (printout t (bind ?*g*) crlf ?*g* crlf)
                        (deffunction f (?a) (bind ?a 7) (bind ?b 1) (bind ?a) (str-cat ?a " " (bind ?b)))
                        (printout t (f 2) crlf)
                        (defrule r (a (x ?v)) =>
                          (printout t ?v " ") (bind ?v 7) (printout t ?v " ") (bind ?v)
                          (printout t ?v crlf))
                        (assert (a (x 1)))
                        (fire)
                        (deffunction g ($?l) (bind ?l 1 2) (printout t ?l " ") (bind ?l) ?l)
                        (printout t (g) crlf)
                        """));
        // the value is gone, not nil
        assertThrows(
                RuntimeException.class,
                () ->
                        run(
                                """
                                (deftemplate a (slot x))
                                (deffunction f () (bind ?b 1) (bind ?b) (assert (a (x ?b))))
                                (f)
                                """));
    }

    @Test
    public void bindUnbindsInARecursiveCall() {
        assertEquals(
                "0 1 2",
                run("""
                (deffunction f (?n)
                  (bind ?m ?n)
                  (bind ?n 99)
                  (if (> ?m 0) then (f (- ?m 1)))
                  (bind ?n)
                  (printout t ?n " "))
                (f 2)
                """)
                        .trim());
    }

    // ---- 4.10: a variable without a value is an error wherever it is read

    @Test
    public void readingAnUnboundVariableIsAnError() {
        String facts = "(deftemplate a (slot x))\n(assert (a (x 1)))\n";
        for (String wrong :
                new String[] {
                    "(defrule r (a) => (printout t \"w\" ?never))\n(fire)",
                    "(defrule r (a) => (printout t (str-cat \"a\" ?never)))\n(fire)",
                    "(defrule r (a) => (if (eq ?never 1) then (printout t yes)))\n(fire)",
                    "(defrule r (exists (a (x ?x))) => (printout t ?x))\n(fire)",
                    "(str-cat \"top\" ?zz)",
                    "(printout t ?zz)",
                    "(printout t ?*zz*)"
                }) {
            RuntimeException e =
                    assertThrows(RuntimeException.class, () -> run(facts + wrong), wrong);
            assertTrue(e.getMessage().contains("unbound"), wrong + ": " + e.getMessage());
        }
        // in a deffunction it is found when the function is defined (Bugs-04 2.3)
        for (String body : new String[] {"(str-cat \"g\" ?zz)", "?zz"}) {
            assertEquals(
                    "The function g was not defined: variable ?zz is unbound",
                    run("(deffunction g () " + body + ")"));
        }
        // foreach and defglobal take the variable itself
        assertEquals(
                "ab 3",
                run(
                        """
                        (defglobal ?*new* = 3)
                        (foreach ?e (create$ a b) (printout t ?e))
                        (printout t " " ?*new* crlf)
                        """));
    }

    // ---- 6.17: the variables of an element that opens a query are its own

    @Test
    public void variablesOfAQuerysFirstElementAreLocal() {
        String facts =
                """
                (deftemplate a (slot x))
                (deftemplate b (slot y))
                (deftemplate c (slot z))
                (assert (c (z 1)) (c (z 2)) (b (y 7)))
                """;
        String query = "(defquery q (declare (variables ?p)) %s)\n";
        String show = "(printout t (run-query q 1) crlf)";
        // no a: every c, and the initial fact the query starts from is not in the rows
        String not = facts + query.formatted("(not (a (x ?v))) (c (z ?v))");
        assertEquals("f-2 (c (z 1) ) f-3 (c (z 2) )", run(not + show));
        assertEquals("", run(not + "(assert (a (x 1)))" + show));
        String two = facts + query.formatted("(test (> ?p 0)) (not (a (x ?v))) (c (z ?v)) (b)");
        assertEquals(
                "f-2 (c (z 1) ) f-4 (b (y 7) ) f-3 (c (z 2) ) f-4 (b (y 7) )", run(two + show));
        assertEquals("", run(two + "(printout t (run-query q 0) crlf)"));
        String exists = facts + query.formatted("(exists (a (x ?v))) (c (z ?v))");
        assertEquals("", run(exists + show));
        assertEquals(
                "f-5 (a (x 1) ) f-2 (c (z 1) ) f-5 (a (x 1) ) f-3 (c (z 2) )",
                run(exists + "(assert (a (x 1)))" + show));
    }

    // ---- 6.5: exists, only, multiple and not around a group in a defquery

    private static final String GROUP_FACTS =
            """
            (deftemplate a (slot x))
            (deftemplate b (slot y))
            (deftemplate c (slot z))
            (assert (a (x 1)) (a (x 2)) (a (x 3)) (b (y 1)) (b (y 2)) (b (y 2.5)) (c (z 1)))
            """;

    private static String group(String conditions, String... values) {
        StringBuilder clips = new StringBuilder(GROUP_FACTS);
        clips.append("(defquery q (declare (variables ?p)) ").append(conditions).append(")\n");
        for (String value : values) {
            clips.append("(printout t (run-query q ").append(value).append(") crlf)\n");
        }
        return run(clips.toString());
    }

    @Test
    public void groupsInAQuery() {
        assertEquals("f-2 (a (x 1) )", group("(a (x ?v)) (exists (b (y ?v)) (c (z ?v)))", "0"));
        assertEquals(
                "f-2 (a (x 1) ) f-3 (a (x 2) )",
                group("(a (x ?v)) (exists (b (y ?w)) (test (> ?w ?v)))", "0"));
        assertEquals("f-4 (a (x 3) )", group("(a (x ?v)) (exists (not (b (y ?v))))", "0"));
        assertEquals(
                "f-3 (a (x 2) ) f-4 (a (x 3) )",
                group("(a (x ?v)) (not (and (b (y ?v)) (c (z ?v))))", "0"));
        assertEquals("f-3 (a (x 2) )", group("(a (x ?v)) (only (b (y ?w)) (test (> ?w ?v)))", "0"));
        assertEquals(
                "f-2 (a (x 1) )", group("(a (x ?v)) (multiple (b (y ?w)) (test (> ?w ?v)))", "0"));
    }

    @Test
    public void groupsInAQueryReadItsParameters() {
        // a second run starts afresh
        assertEquals(
                "f-2 (a (x 1) ) ||f-2 (a (x 1) )",
                group("(a (x ?v)) (exists (b (y ?p)) (test (< ?v ?p)))", "2", "3", "2"));
    }

    @Test
    public void groupThatOpensAQuery() {
        // alone it answers the initial fact; before a pattern its variables are its own
        assertEquals("f-1 (_initialFact)", group("(exists (a (x ?v)) (b (y ?v)))", "0"));
        assertEquals("", group("(not (and (a (x ?v)) (b (y ?v))))", "0"));
        assertEquals("f-8 (c (z 1) )", group("(exists (a (x ?z)) (b (y ?z))) (c (z ?z))", "0"));
        // nested: no a without a b of its value
        assertEquals("", group("(not (and (a (x ?v)) (not (and (b (y ?v)) (c)))))", "0"));
        assertEquals(
                "f-1 (_initialFact)",
                group("(not (and (a (x ?v&:(< ?v 3))) (not (and (b (y ?v)) (c)))))", "0"));
    }

    @Test
    public void templateInsideAQuerysGroupIsInUse() {
        assertEquals(
                "Cannot undefine deftemplate c while it is in use.|FALSE",
                run(
                        """
                        (deftemplate a (slot x))
                        (deftemplate c (slot z))
                        (defquery q (declare (variables ?p)) (a (x ?v)) (not (and (a) (c (z ?v)))))
                        (printout t (undeftemplate c) crlf)
                        """));
    }

    // ---- 6.7: run-graph-query with an unknown query, and with a graph that is no variable

    @Test
    public void runGraphQueryChecksItsArguments() throws Exception {
        Path data = Files.createTempFile("morendo-graph", ".clp");
        try {
            Files.writeString(data, GRAPH);
            String load = "(load-graph \"%s\")".formatted(data.toString().replace("\\", "/"));
            String query = "(defgraphquery g (declare (variables ?p)) (Node (nodeType ?p)))\n";
            String bound =
                    run(query + "(bind ?d " + load + ")(printout t (run-graph-query ?d g n))");
            assertTrue(bound.contains("Node"), bound);
            assertEquals(bound, run(query + "(printout t (run-graph-query " + load + " g n))"));
            for (String[] wrong :
                    new String[][] {
                        {load + " nosuch n", "no graph query named nosuch"},
                        {"5 g n", "the first argument is not a graph of load-graph"},
                        {load, "run-graph-query takes the graph"}
                    }) {
                Exception e =
                        assertThrows(
                                RuntimeException.class,
                                () -> run(query + "(run-graph-query " + wrong[0] + ")"));
                assertTrue(e.getMessage().contains(wrong[1]), e.getMessage());
            }
        } finally {
            Files.deleteIfExists(data);
        }
    }

    // ---- 6.10: cube definitions and rules that were accepted and did not work

    @Test
    public void aCubequeryMayOpenARule() {
        assertEquals(
                "east 10010|total 11110 west|east 10011|total 11111 west",
                runCube(
                        """
                        (defrule b ?c <- (cubequery (S (Total ?t&:(> ?t 20)))) (ask (r ?r))
                          => (printout t "total " ?t " " ?r crlf))
                        (defrule a (declare (salience 200)) (cubequery (S (Region "east") (Total ?t)))
                          => (printout t "east " ?t crlf))
                        (assert (ask (r "west")))
                        (fire)
                        (assert (sale (region "east") (year 4) (amount 1)))
                        (fire)
                        """));
    }

    @Test
    public void aQueryParameterFiltersACube() {
        String query = "(defquery q (declare (variables ?p)) %s)\n";
        String count = "(printout t (length$ (run-query q %s)) \" \")";
        assertEquals(
                "1 1 0",
                runCube(
                                query.formatted("(cubequery (S (Region ?p) (Total 10010|100)))")
                                        + count.formatted("\"east\"")
                                        + count.formatted("\"west\"")
                                        + count.formatted("\"north\""))
                        .trim());
        assertEquals(
                "1 0",
                runCube(
                                query.formatted("(cubequery (S (Region ~?p) (Total 11010))) (sale)")
                                                .replace("(sale)", "(sale (year 2))")
                                        + count.formatted("\"west\"")
                                        + count.formatted("\"east\""))
                        .trim());
        assertEquals(
                "1 0",
                runCube(
                                query.formatted("(cubequery (S (Total ?p)))")
                                        + count.formatted("11110")
                                        + count.formatted("5"))
                        .trim());
        assertEquals(
                "0 1",
                runCube(
                                query.formatted("(cubequery (S (Year ?p&:(> ?p 1)) (Total ?t)))")
                                        + count.formatted("1")
                                        + count.formatted("3"))
                        .trim());
    }

    @Test
    public void aCubesMeasureReadsAVariableWithAPredicate() {
        assertEquals(
                "P|11100",
                runCube(
                        """
                        (defcube P <- (sale (region ?r) (amount ?a&:(> ?a 50)))
                          (dimension Region ?r) (Total (sum ?a)))
                        (defrule p (cubequery (P (Total ?t))) => (printout t ?t crlf))
                        (fire)
                        """));
    }

    @Test
    public void aFaultyCubeIsRefusedWithTheReason() {
        for (String[] wrong :
                new String[][] {
                    {"(sale (region ?r))", "no source binds ?a of measure Total"},
                    {"(sale (nosuch ?r) (amount ?a))", "template sale has no slot nosuch"},
                    {"(not (sale (region ?r) (amount ?a)))", "a source must be a pattern"},
                    {"(nosuch (region ?r) (amount ?a))", "there is no template nosuch"}
                }) {
            assertEquals(
                    "Cube U: " + wrong[1] + "|FALSE|S",
                    runCube(
                            "(printout t (defcube U <- "
                                    + wrong[0]
                                    + " (dimension Region ?r) (Total (sum ?a))) crlf)(cubes)"));
        }
    }

    @Test
    public void aCubeIsRedefinedUnlessItIsInUse() {
        String max =
                """
                (defcube S <- (sale (region ?r) (amount ?a)) (dimension Region ?r) (Top (max ?a)))
                (do-for-all-facts ((?f S)) TRUE (printout t "cube" crlf))
                (defrule top (cubequery (S (Top ?t))) => (printout t ?t crlf))
                (fire)
                """;
        assertEquals("S|cube|10000", runCube(max));
        // the same definition again, in use or not
        assertEquals(
                "11110",
                runCube(
                        """
                        (defrule total (cubequery (S (Total ?t))) => (printout t ?t crlf))
                        (defcube S <- (sale (region ?r) (year ?y) (amount ?a))
                          (dimension Region ?r) (dimension Year ?y) (Total (sum ?a)))
                        (fire)
                        """));
        assertEquals(
                "Cannot redefine defcube S while it is in use.|11110",
                runCube(
                        """
                        (defrule total (cubequery (S (Total ?t))) => (printout t ?t crlf))
                        (defcube S <- (sale (region ?r) (amount ?a)) (dimension Region ?r)
                          (Top (max ?a)))
                        (fire)
                        """));
    }

    @Test
    public void aCubeInAnotherModuleReadsATemplateOfMain() {
        assertEquals(
                "M|10000",
                runCube(
                        """
                        (defmodule B)
                        (defcube M <- (sale (region ?r) (amount ?a)) (dimension Region ?r)
                          (Top (max ?a)))
                        (defrule m (cubequery (M (Top ?t))) => (printout t ?t crlf))
                        (fire)
                        """));
    }

    // ---- 6.18: a cube with the name of a template

    @Test
    public void aCubeCannotHaveATemplatesName() {
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                java.time.Duration.ofSeconds(20),
                () ->
                        assertEquals(
                                "Cube sale: a template has that name|FALSE",
                                runCube(
                                        """
                                        (printout t (defcube sale <- (sale (region ?r) (amount ?a))
                                          (dimension Region ?r) (Total (sum ?a))) crlf)
                                        """)));
    }

    // ---- 6.11: an unset value does not count in a measure

    @Test
    public void measuresLeaveOutUnsetValues() {
        for (String[] measure :
                new String[][] {
                    {"sum", "30"},
                    {"average", "15"},
                    {"stdev", "5"},
                    {"min", "10"},
                    {"max", "20"},
                    {"median", "15"},
                    {"70-percentile", "20"},
                    {"80-percentile", "20"},
                    {"90-percentile", "20"}
                }) {
            String cube =
                    """
                    (deftemplate sale (slot region) (slot amount))
                    (defcube C <- (sale (region ?r) (amount ?a)) (dimension Region ?r) (M (%s ?a)))
                    (assert (sale (region a)) (sale (region b) (amount 10))
                      (sale (region c) (amount 20)) (sale (region d)))
                    (defquery all (declare (variables ?p)) (cubequery (C (M ?p))))
                    (defquery unset (declare (variables ?p)) (cubequery (C (Region a) (M ?p))))
                    (printout t (length$ (run-query all %s)) " " (length$ (run-query unset 0)) crlf)
                    """;
            assertEquals("C|1 1", run(cube.formatted(measure[0], measure[1])), measure[0]);
        }
    }

    // ---- 6.19: a template's slot with the name of a temporal attribute

    @Test
    public void assertTemporalSetsTheTemplatesOwnSlots() {
        assertEquals(
                "1 2",
                run(
                        """
                        (deftemplate link (slot source) (slot target))
                        (assert-temporal (link (source 1) (target 2) (expiration-time 4102444800000)))
                        (do-for-all-facts ((?f link)) TRUE
                          (printout t (fact-slot-value ?f source) " " (fact-slot-value ?f target) crlf))
                        """));
    }

    // ---- 6.14: lists in a temporal fact; its window in a saved file

    @Test
    public void assertTemporalTakesAListVariable() {
        assertEquals(
                "(a 1 2 c)",
                run(
                        """
                        (deftemplate m (slot a) (multislot items))
                        (bind ?l (create$ 1 2))
                        (assert-temporal (m (a z) (items a ?l c)))
                        (do-for-all-facts ((?f m)) TRUE
                          (printout t (fact-slot-value ?f items) crlf))
                        """));
    }

    @Test
    public void savedTemporalFactsKeepTheirWindow() throws Exception {
        Path file = Files.createTempFile("morendo-facts", ".clp");
        try {
            String path = file.toString().replace("\\", "/");
            String evt = "(deftemplate evt (slot a))\n";
            run(
                    evt
                            + """
                            (assert-temporal (evt (effective-time 5) (expiration-time 4102444800000)
                              (source "http://x y") (service-type s) (validity 3) (a "long")))
                            (assert-temporal (evt (expiration-time 1) (a over)))
                            (assert (evt (a plain)))
                            (save-facts "%s")
                            """
                                    .formatted(path));
            assertEquals(
                    """
                    (evt (a "long") (effective-time 5) (expiration-time 4102444800000) \
                    (service-type "s") (source "http://x y") (validity 3))
                    (evt (a over) (effective-time 0) (expiration-time 1))
                    (evt (a plain))
                    """,
                    Files.readString(file).replace("\r\n", "\n"));
            for (String load : new String[] {"load-facts", "load-stream"}) {
                Rete engine = new Rete();
                try {
                    engine.loadRuleset(
                            new java.io.ByteArrayInputStream(
                                    (evt + "(" + load + " \"" + path + "\")")
                                            .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                    StringBuilder facts = new StringBuilder();
                    for (Object fact : engine.getDeffacts()) {
                        if (fact instanceof org.morendo.rete.TemporalFact t) {
                            facts.append(t.getEffectiveTime()).append('-');
                            facts.append(t.getExpirationTime()).append(t.getSource()).append(' ');
                        }
                    }
                    assertEquals("5-4102444800000http://x y 0-1 ", facts.toString(), load);
                } finally {
                    engine.close();
                }
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }

    // ---- 7.5: a blocking command waits for its own result

    @Test
    public void aBlockingCommandWaitsForItself() {
        Rete engine = new Rete();
        try {
            org.morendo.messagerouter.StringChannel channel =
                    engine.getMessageRouter().openChannel("bugs03");
            // the first (readline t) is answered at once, the second half a second later
            java.util.concurrent.atomic.AtomicInteger lines =
                    new java.util.concurrent.atomic.AtomicInteger();
            engine.setInputSupplier(
                    () -> {
                        if (lines.incrementAndGet() > 1) {
                            try {
                                Thread.sleep(500);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                            }
                        }
                        return "line";
                    });
            channel.executeCommand("(readline t)");
            channel.executeCommand("(readline t)");
            List<String> results = new ArrayList<>();
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                    java.time.Duration.ofSeconds(30),
                    () ->
                            channel.executeCommand(
                                    "(+ 40 2)",
                                    event -> {
                                        if (event.getType()
                                                == org.morendo.messagerouter.MessageEvent.Type
                                                        .RESULT) {
                                            results.add(String.valueOf(event.getMessage()).trim());
                                        }
                                    }));
            assertEquals("42", results.get(results.size() - 1), results.toString());
            // a command another one takes off the queue never runs: the wait ends all the same
            channel.executeCommand("(progn (readline t) (read-command))");
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                    java.time.Duration.ofSeconds(30),
                    () -> channel.executeCommand("(+ 1 1)", true));
        } finally {
            engine.close();
        }
    }

    // ---- 7.9: a file name with a colon was taken for a URL

    @Test
    @DisabledOnOs(OS.WINDOWS)
    public void aFileNameMayHaveAColon() throws Exception {
        // a relative name: an absolute one does not look like a URL
        Path file = Path.of("rules:v1 test.clp");
        Files.writeString(file, "(printout t read)");
        try {
            assertEquals("readTRUE", run("(printout t (batch \"rules:v1 test.clp\"))"));
        } finally {
            Files.delete(file);
        }
        String missing = run("(batch \"rules:v2.clp\")");
        assertTrue(missing.contains("rules:v2.clp: no such file"), missing);
        assertTrue(missing.contains("unknown protocol: rules"), missing);
    }

    // ---- 6.20: facts inside slots printed as Java objects

    @Test
    public void aSlotThatHoldsAFactPrintsItsAddress() {
        String out =
                run(
                        """
                        (deftemplate p (slot n) (multislot m))
                        (deftemplate a (slot x))
                        (defrule r ?f <- (a (x ?x)) => (assert (p (n ?f) (m ?f 1))))
                        (assert (a (x 1)))
                        (fire)
                        (facts)
                        """);
        assertTrue(out.contains("(p (n <Fact-2>) (m <Fact-2> 1) )"), out);
    }

    @Test
    public void aCubeQuerysRowPrintsItsFacts() throws Exception {
        Rete engine = new Rete();
        try {
            engine.loadRuleset(
                    new ByteArrayInputStream(
                            (CUBE
                                            + "(defquery q (declare (variables ?x)) (ask (r ?x))"
                                            + " (cubequery (S (Region ?x) (Total ?t)))) (assert"
                                            + " (ask (r \"east\")))")
                                    .getBytes(StandardCharsets.UTF_8)));
            List<?> rows =
                    engine.getDefquery("q")
                            .executeQuery(
                                    engine,
                                    engine.getWorkingMemory(),
                                    new Parameter[] {new ValueParam(ValueType.STRING, "east")});
            String row = ConversionUtils.formatTuples(rows);
            assertTrue(
                    row.matches(".*\\(Total 10010\\) \\(dataset <Fact-\\d+> <Fact-\\d+>\\) \\)"),
                    row);
        } finally {
            engine.close();
        }
    }

    // ---- 8.10: compileError and ruleRemoved were never called

    @Test
    public void theCompilersListenersHearOfEveryRule() {
        Rete engine = new Rete();
        List<String> heard = new ArrayList<>();
        engine.getRuleCompiler()
                .addListener(
                        new CompilerListener() {
                            @Override
                            public void ruleAdded(CompileEvent event) {
                                heard.add("+" + event.getRule().getName());
                            }

                            @Override
                            public void ruleRemoved(CompileEvent event) {
                                heard.add("-" + event.getRule().getName());
                            }

                            @Override
                            public void compileError(CompileEvent event) {
                                heard.add("!" + event.getMessage());
                            }
                        });
        try {
            engine.loadRuleset(
                    new ByteArrayInputStream(
                            """
                            (deftemplate p (slot n))
                            (defrule a (p (n 1)) => )
                            (defrule b => )
                            (defrule a (p (n 2)) => )
                            (defrule c (p (n 1)) => (nosuch 1))
                            (defrule d (q (n 1)) => )
                            (undefrule b)
                            (defrule e => )
                            (defmodule M)
                            (defrule f => )
                            (clear)
                            """
                                    .getBytes(StandardCharsets.UTF_8)));
        } finally {
            engine.close();
        }
        assertEquals("+a +b -a +a", String.join(" ", heard.subList(0, 4)));
        assertTrue(heard.get(4).startsWith("!c was not added: "), heard.get(4));
        assertTrue(heard.get(4).contains("nosuch"), heard.get(4));
        assertTrue(heard.get(5).startsWith("!d was not added: "), heard.get(5));
        assertEquals("-b +e +f", String.join(" ", heard.subList(6, 9)));
        assertEquals(
                List.of("-a", "-e", "-f"),
                heard.subList(9, heard.size()).stream().sorted().toList());
    }

    // ---- 8.9: a rule that does not compile was left out, and the load answered TRUE

    @Test
    public void whatCannotBeDefinedIsAFailureOfTheLoad(@TempDir Path dir) throws Exception {
        String template = "(deftemplate p (slot n)) ";
        String good = template + "(defrule ok (p (n 1)) => (printout t ok))";
        for (String bad :
                List.of(
                        "(defrule r (p (n 1)) => (nosuch 1))",
                        "(defrule r (p (n 1|2)) (or (p (n 3)) (q (n 1))) => )",
                        "(defrule r (Accuont (n 1)) => )",
                        "(assert (p (n 1))) (deftemplate p (slot m))",
                        "(deffunction printout (?x) ?x)",
                        "(defclass no.such.Type)",
                        "(batch \"no-such-file.clp\")",
                        "(load-facts \"no-such-file.clp\")")) {
            Path file = dir.resolve("bad.clp");
            Files.writeString(file, good + bad + " (defglobal ?*after* = FALSE)");
            String path = file.toString().replace('\\', '/');
            String out = run("(printout t (batch \"" + path + "\") crlf) (printout t ?*after*)");
            assertTrue(out.endsWith("FALSE|FALSE"), bad + ": " + out);
            RuleBase base = new RuleBase().eval(good).load(path);
            IllegalArgumentException e =
                    assertThrows(IllegalArgumentException.class, () -> base.newEngine(), bad);
            assertTrue(e.getMessage().startsWith(path + ": "), bad + ": " + e.getMessage());
            assertTrue(e.getMessage().length() > path.length() + 10, bad + ": " + e.getMessage());
        }
        assertEquals(
                "TRUE|FALSE",
                run(good
                                + "(printout t (build \"(defrule a (p (n 1)) => )\") crlf)"
                                + " (printout t (build \"(defrule b (p (n 1)) => (nosuch))\")"
                                + " crlf)")
                        .replaceFirst("Rule b was not added[^|]*\\|+", ""));
        new RuleBase().eval(good + "(defglobal ?*off* = FALSE) (retract 99)").newEngine().close();
    }

    // ---- 6.21: a query that names something that does not exist

    @Test
    public void aQueryIsCheckedLikeARule() {
        for (String patterns :
                List.of(
                        "(nosuch (n ?p))",
                        "(a (nosuch ?p))",
                        "(a (nosuch 3))",
                        "(a (x ?p&:(nosuch ?p)))",
                        "(a (x ?p)) (test (nosuch ?p))",
                        "(a (x ?p)) (b (x ?w&:(nosuch ?w ?p)))",
                        "(a (x ?p)) (not (nosuch (x ?p)))",
                        "(a (x ?p)) (exists (b (nosuch ?p)))",
                        "(a (x ?p)) (not (and (b (x 1)) (nosuch (x ?p))))")) {
            String out =
                    run(
                            QUERY_FACTS
                                    + "(defquery q (declare (variables ?p)) "
                                    + patterns
                                    + ") (printout t crlf \"next\")");
            assertTrue(out.startsWith("Query q was not added. "), patterns + ": " + out);
            assertTrue(out.contains("nosuch"), patterns + ": " + out);
            assertTrue(out.endsWith("|next"), patterns + ": " + out);
        }
    }

    // ---- 6.22: a variable that nothing binds was left out or nil in a query

    @Test
    public void aQuerysVariablesAreBoundBeforeTheyAreRead() {
        for (String patterns :
                List.of(
                        "(a (x ?p)) (b (x ?y&~?z))",
                        "(a (x ?p)) (b (x ~?z))",
                        "(a (x ?p)) (test (> ?z 1))",
                        "(a (x ?p)) (test (> (+ 1 ?z) 1))",
                        "(a (x ?p)) (b (x ?w&:(> ?w ?z)))",
                        "(a (x ?p)) (b (x =(+ ?z 1)))",
                        "(a (x ?p)) (not (b (x ?z))) (test (> ?z 1))",
                        "(a (x ?p)) (not (and (b (x ?z)) (c (x ?z)))) (b (y ~?z))")) {
            IllegalArgumentException e =
                    assertThrows(IllegalArgumentException.class, () -> rows(patterns, 1), patterns);
            assertTrue(e.getMessage().contains("?z is used before it is bound"), e.getMessage());
        }
        // a slot may read a variable of a later slot, a global and a loop's own variable
        rows("(a (x ?v&:(> ?v ?w)) (y ?w)) (b (x ?p))", 1);
        assertEquals(
                "1",
                run(
                        QUERY_FACTS
                                + "(defglobal ?*g* = 0) (defquery q (declare (variables ?p)) (a (x"
                                + " ?p)) (test (> ?p ?*g*))) (printout t (length$ (run-query q"
                                + " 1)))"));
    }

    // ---- 6.23: a cube was defined without the rule that fills it

    @Test
    public void aCubeWhoseRuleIsRefusedIsNotDefined() {
        String bad =
                "(defcube S <- (sale (region ?r) (year ?y) (amount ?a&:(nosuch ?a)))"
                        + " (dimension Region ?r) (Total (sum ?a)))";
        String out =
                run(
                        "(deftemplate sale (slot region) (slot year) (slot amount)) "
                                + bad
                                + "(printout t \"[\") (cubes) (printout t \"]\")");
        assertTrue(out.startsWith("Cube S: "), out);
        assertTrue(out.contains("nosuch"), out);
        assertTrue(out.endsWith("[]"), out);
        // the definition that worked stays
        out =
                runCube(
                        bad
                                + "(defrule r (ask (r ?r)) (cubequery (S (Region ?r) (Total ?t)))"
                                + " => (printout t crlf \"total \" ?t))"
                                + "(assert (ask (r \"west\"))) (fire)");
        assertTrue(out.startsWith("Cube S: "), out);
        assertTrue(out.endsWith("total 100"), out);
    }

    // ---- 4.11: load-function answered TRUE for a class that is not there

    /** A function whose constructor fails. */
    public static class Broken extends org.morendo.rete.functions.math.Abs {
        public Broken() {
            throw new IllegalStateException("no licence");
        }
    }

    @Test
    public void whatIsNotLoadedIsReported() {
        String broken = Broken.class.getName();
        for (String[] load :
                new String[][] {
                    {"load-function", "org.morendo.rete.functions.math.Abs"},
                    {"load-function-group", "org.morendo.rete.functions.type.TypeFunctions"},
                    {"load-measure", "org.morendo.rete.measures.SumMeasure"},
                    {"load-measure-group", "org.morendo.rete.measures.AggregateGroup"}
                }) {
            String name = load[0];
            String call = "(printout t (" + name + " ";
            assertEquals("TRUE", run(call + load[1] + "))"), name);
            assertEquals(
                    name + ": there is no class no.such.Type|FALSE",
                    run(call + "no.such.Type " + load[1] + "))"));
            String out = run(call + "java.lang.String))");
            assertTrue(out.startsWith(name + ": java.lang.String is not a org.morendo."), out);
            assertTrue(out.endsWith("|FALSE"), out);
            assertEquals("FALSE", run(call + "))"));
        }
        assertEquals(
                "load-function: cannot create a "
                        + broken
                        + ": java.lang.IllegalStateException: no licence|FALSE",
                run("(printout t (load-function \"" + broken + "\"))"));
    }

    // ---- 9.2: output to nil or a name that is not open went to the terminal

    @Test
    public void outputGoesOnlyToOpenNames() {
        String unknown = "no router named log is open for writing";
        assertEquals("", run("(printout nil \"x\" crlf) (format nil \"%d\" 1)"));
        // what is not printed is not evaluated, as in CLIPS
        assertEquals(
                "0", run("(defglobal ?*g* = 0) (printout nil (bind ?*g* 5)) (printout t ?*g*)"));
        assertEquals(unknown, run("(printout log \"a\" 1 2 crlf)"));
        assertEquals(
                unknown + "|[]", run("(printout t (str-cat \"[\" (format log \"%d\" 1) \"]\"))"));
        assertEquals(
                unknown + "|after",
                run(
                        "(deftemplate p (slot n)) (assert (p (n 1)))(defrule r ?f <- (p (n 1)) =>"
                                + " (printout log a) (printout t after))(fire)"));
        for (String name : List.of("t", "stdout", "stderr", "stdwrn", "wdisplay", "werror")) {
            assertEquals("x", run("(printout " + name + " x)"), name);
        }
        assertEquals("", run("(defglobal ?*log* = nil) (printout ?*log* x)"));
    }

    // ---- 9.3: analysis functions that gave no result

    private static final String DISTANCES =
            "e temporal distance: 30000 ms; rules without temporal elements use it too|"
                    + "g temporal distance: 2592030000 ms|"
                    + "p temporal distance: 0 ms; rules without temporal elements use it too";

    private static final String TEMPORAL_RULES =
            """
            (deftemplate e (slot n)) (deftemplate g (slot n)) (deftemplate p (slot n))
            (defrule t1 (temporal (declare ?a (relative-time 30)) (e (n ?x)))
              (temporal (declare ?b (relative-time 2592000)) (g (n ?x))) => )
            (defrule t2 (p (n ?x)) (test (> ?x 1)) (not (and (p (n 6)) (e (n ?x)))) => )
            """;

    @Test
    public void theTemporalDistancesAreReported(@TempDir Path dir) throws Exception {
        assertEquals(DISTANCES, run(TEMPORAL_RULES + "(calculate-temporal-distance)"));
        String rules = dir.resolve("rules.clp").toString().replace('\\', '/');
        String out = dir.resolve("out.txt").toString().replace('\\', '/');
        Files.writeString(Path.of(rules), TEMPORAL_RULES);
        assertEquals(
                "TRUE",
                run(
                        "(printout t (calculate-temporal-distance \"%s\" \"%s\"))"
                                .formatted(rules, out)));
        assertEquals(
                DISTANCES,
                Files.readString(Path.of(out)).strip().replace(System.lineSeparator(), "|"));
        // more than 24 days, in milliseconds
        assertTrue(
                run("(deftemplate e (slot n)) (set-temporal-distance e 2592000) (ppdeftemplate e)")
                        .endsWith(";; temporal distance: 2592000000 ms"));
    }

    @Test
    public void partialMatchCostAnswersTheCost() {
        String rules =
                """
                (deftemplate p (slot n) (slot k) (multislot m)) (deftemplate e (slot n))
                (defrule r ?f <- (p (n ?x) (k ?k) (m a ? b)) (e (n ?x)) (test (> ?x 1)) => )
                (defrule o (p (n ?x)) (or (p (k ?x)) (e (n ?x))) => )
                (set-distinct-count p n 5) (set-distinct-count p k 3)
                (set-distinct-count p m 7) (set-distinct-count e n 11)
                """;
        assertEquals("1155", run(rules + "(printout t (partial-match-cost r))"));
        assertEquals("70", run(rules + "(printout t (partial-match-cost o))"));
        IllegalArgumentException e =
                assertThrows(
                        IllegalArgumentException.class, () -> run("(partial-match-cost nosuch)"));
        assertEquals("partial-match-cost: no rule named nosuch", e.getMessage());
    }

    @Test
    public void generatedFactsSatisfyTheRule() {
        String templates =
                """
                (deftemplate p (slot n) (slot k) (multislot tags)) (deftemplate e (slot n))
                (deftemplate t (slot i (type INTEGER)) (slot s (type STRING)))
                (defclass woolfel.examples.model.Account)
                """;
        for (String patterns :
                List.of(
                        "(p (n ~\"bob\"))",
                        "(p (n \"x\"|\"y\"))",
                        "(p (n ?x&~3&~4))",
                        "(p (tags x y))",
                        "(p (tags a|b ?x&:(numberp ?x)))",
                        "(p (tags ?a $?r)) (test (> (length$ $?r) 1))",
                        "(p (n ?x&:(> ?x 5)&:(< ?x 6)))",
                        "(p (n ?x) (k ?y&~?x))",
                        "(p (n ?x) (k =(+ ?x 10))) (e (n =(* ?x 7)))",
                        "(p (n ?x)) (e (n ?y&:(> ?y ?x))) (test (> ?x 10))",
                        "(p (n ?x)) (e (n ?y)) (test (= (+ ?x ?y) 100))",
                        "(t (i ?i&~1&~2) (s ?s)) (t (i ?j&:(> ?j ?i)) (s ~?s))",
                        "(multiple (p (n 4))) (multiple (e (n ?x)))",
                        "(exists (p (n ?v))) (e (n ?v&:(> ?v 20)))",
                        "(not (p (n 8))) (e (n ?x&:(stringp ?x)))",
                        "(forall (p (n ?x)) (e (n ?x)))",
                        "(woolfel.examples.model.Account (first ?x&~\"ann\")) (p (n ?x))")) {
            String rule = templates + "(defrule r " + patterns + " => (printout t \"fired\" crlf))";
            String out = run(rule + "(printout t (test-rule r))");
            assertTrue(out.contains("|fired|"), patterns + ": " + out);
            assertTrue(out.endsWith("TRUE"), patterns + ": " + out);
        }
        String none = "(deftemplate p (slot n)) (defrule r (p (n ?x&:(> ?x 5)&:(< ?x 5))) => )";
        assertEquals(
                "test-rule: found no facts for rule r|FALSE",
                run(none + "(printout t (test-rule r))"));
        // what was watched before is watched after it
        String after = templates + "(defrule r (e (n 1)) => ) %s (test-rule r) (assert (e (n 2)))";
        assertFalse(run(after.formatted("")).contains("(e (n 2) )"));
        assertTrue(run(after.formatted("(watch facts)")).endsWith("==> f-3 (e (n 2) )"));
    }

    // ---- 1.7: only the outermost call of a rule was looked at

    @Test
    public void anUnknownFunctionAnywhereInARuleIsRefused() {
        String start = "(deftemplate p (slot n) (multislot m)) (deffunction ok (?x) ?x) ";
        for (String rule :
                List.of(
                        "(p (n ?x)) (test (> (nosuch ?x) 1)) =>",
                        "(p (n ?x&:(> (nosuch ?x) 1))) =>",
                        "(p (n =(nosuch 1))) =>",
                        "(p (m ?x&:(nosuch ?x) $?)) =>",
                        "(not (and (p (n 1)) (test (ok (nosuch 1))))) =>",
                        "(p (n ?x)) => (printout t (nosuch ?x))",
                        "(p (n ?x)) => (if (> ?x 1) then (ok 1) else (ok (nosuch ?x)))",
                        "(p (n ?x)) => (loop-for-count (?i 1 3) do (nosuch ?i))",
                        "(p (n ?x)) => (assert (p (n 1) (m a (nosuch ?x))))",
                        "?f <- (p (n ?x)) => (modify ?f (n (nosuch ?x)))")) {
            String out = run(start + "(defrule r " + rule + " )");
            assertTrue(out.startsWith("Rule r was not added. "), rule + ": " + out);
            assertTrue(out.contains("nosuch"), rule + ": " + out);
        }
        assertEquals(
                "6",
                run(
                        start
                                + "(assert (p (n 1))) (defrule r ?f <- (p (n 1)) => (bind ?s 0)"
                                + " (loop-for-count (?i 1 3) do (bind ?s (+ ?s (ok ?i))))"
                                + " (modify ?f (n (ok ?s)) (m 1 (ok 2))) (printout t ?s)) (fire)"));
        String out =
                run(
                        start
                                + "(defquery q (declare (variables ?x)) (p (n ?x))"
                                + " (test (ok (nosuch ?x))))");
        assertTrue(out.startsWith("Query q was not added. "), out);
    }

    // ---- 11.1: a java.sql.Date or java.sql.Time in the time functions and in save-facts

    @Test
    public void sqlDatesWorkInTheTimeFunctions() throws Exception {
        Rete engine = new Rete();
        try {
            StringWriter out = new StringWriter();
            engine.addPrintWriter("test", out);
            engine.loadRuleset(
                    new ByteArrayInputStream(
                            """
                            (deftemplate orders (slot v))
                            (defrule r (orders (v ?v&:(before ?v (now))))
                              => (printout t "old " (eq-year ?v ?v) (after ?v (now)) crlf))
                            """
                                    .getBytes(StandardCharsets.UTF_8)));
            Deftemplate orders = (Deftemplate) engine.findTemplate("orders");
            Object[] values = {
                java.sql.Date.valueOf("2020-01-02"),
                java.sql.Time.valueOf("10:11:12"),
                java.sql.Timestamp.valueOf("2020-01-02 10:11:12")
            };
            for (Object value : values) {
                Deffact fact = (Deffact) orders.createFact(new Object[] {new Slot("v", value)}, -1);
                engine.assertFact(fact);
                assertEquals(
                        "(orders (v \""
                                + java.time.Instant.ofEpochMilli(((java.util.Date) value).getTime())
                                + "\"))",
                        fact.toSaveString());
            }
            assertEquals(3, engine.fire());
            assertEquals(
                    "old TRUEFALSE|old TRUEFALSE|old TRUEFALSE",
                    out.toString().strip().replace(System.lineSeparator(), "|"));
        } finally {
            engine.close();
        }
    }

    // ---- 11.2: createFact(List, long) refuses a slot the template doesn't have

    @Test
    public void createFactFromAListRefusesAnUnknownSlot() throws Exception {
        Rete engine = new Rete();
        try {
            engine.loadRuleset(
                    new ByteArrayInputStream(
                            "(deftemplate p (slot a) (slot b (default 7)))"
                                    .getBytes(StandardCharsets.UTF_8)));
            Deftemplate p = (Deftemplate) engine.findTemplate("p");
            IllegalArgumentException e =
                    assertThrows(
                            IllegalArgumentException.class,
                            () -> p.createFact(List.of(new Slot("a", 1), new Slot("zz", 2)), -1));
            assertEquals("template p has no slot named zz", e.getMessage());
            assertThrows(
                    IllegalArgumentException.class,
                    () -> p.createFact(List.of(new Slot("a", 1), new Slot("a", 2)), -1));
            assertEquals(
                    "(p (a 1) (b 7))",
                    ((Deffact) p.createFact(List.of(new Slot("a", 1)), -1)).toSaveString());
        } finally {
            engine.close();
        }
    }

    // ---- 11.3: a fact is found by its id without a search of every fact

    @Test
    public void factsAreFoundByIdThroughModifyRetractResetAndClear() throws Exception {
        assertEquals(
                "TRUE FALSE 3|5|TRUE FALSE|TRUE FALSE|FALSE",
                run(
                        """
                        (deftemplate p (slot a))
                        (deffacts d (p (a 9)))
                        (assert (p (a 1)) (p (a 2)) (p (a 3)))
                        (retract 3)
                        (printout t (fact-existp 2) " " (fact-existp 3) " " (fact-slot-value 4 a)
                          crlf)
                        (modify 2 (a 5))
                        (printout t (fact-slot-value 2 a) crlf)
                        (assert (p (a 7)))
                        (printout t (fact-existp 5) " ")
                        (retract 5)
                        (printout t (fact-existp 5) crlf)
                        (reset)
                        (printout t (fact-existp 2) " " (fact-existp 3) crlf)
                        (clear)
                        (printout t (fact-existp 2) crlf)
                        """));
        Rete engine = new Rete();
        try {
            engine.loadRuleset(
                    new ByteArrayInputStream(
                            "(deftemplate p (slot a))".getBytes(StandardCharsets.UTF_8)));
            Deftemplate p = (Deftemplate) engine.findTemplate("p");
            int count = 20000;
            for (int i = 0; i < count; i++) {
                engine.assertFact(p.createFact(new Object[] {new Slot("a", i)}, -1));
            }
            // it took seconds when each retract searched every fact
            assertTimeout(
                    Duration.ofSeconds(5),
                    () -> {
                        for (long id = count + 1; id > 1; id--) {
                            engine.retractById(id);
                        }
                    });
            assertEquals(1, engine.getDeffactCount());
            assertThrows(
                    org.morendo.rete.exception.RetractException.class, () -> engine.retractById(2));
        } finally {
            engine.close();
        }
    }
}
