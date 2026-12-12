package woolfel.rete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.morendo.rete.Rete;
import org.morendo.rete.RuleBase;

import woolfel.examples.model.Account;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Regression tests for the defects listed in the fourth bug analysis (Bugs-04). */
public class Bugs04Test {

    /** Runs CLIPS text in a fresh engine and returns what it printed, lines joined by '|'. */
    static String run(String clips) {
        return Bugs02Test.run(clips);
    }

    /** The message of the error the CLIPS text ends with. */
    static String error(String clips) {
        return String.valueOf(assertThrows(RuntimeException.class, () -> run(clips)).getMessage());
    }

    // ---- 3.1: assert of an unknown template is an error

    @Test
    public void assertOfAnUnknownTemplateIsAnError() {
        assertTrue(error("(assert (nosuch (a 1)))").contains("Unknown template: nosuch"));
        assertTrue(error("(assert-string \"(nosuch (a 1))\")").contains("nosuch"));
        assertTrue(
                error(
                                """
                                (deffunction f () (assert (nosuch (a 1))) (printout t "on" crlf) 7)
                                (f)
                                """)
                        .contains("nosuch"));
        assertThrows(
                RuntimeException.class,
                () ->
                        new RuleBase()
                                .eval("(deftemplate ok1 (slot a)) (assert (nosuch (a 1)))")
                                .newEngine());
    }

    // ---- 2.1: loop variables are local to their loop

    @Test
    public void loopVariablesAreLocal() {
        assertEquals(
                "1 2 3 after 10|a b after 10 20|a b after 10 20",
                run(
                        """
                        (progn (bind ?i 10) (bind ?i-index 20)
                          (loop-for-count (?i 1 3) do (printout t ?i " "))
                          (printout t "after " ?i crlf)
                          (foreach ?i (create$ a b) (printout t ?i " "))
                          (printout t "after " ?i " " ?i-index crlf)
                          (progn$ (?i (create$ a b)) (printout t ?i " "))
                          (printout t "after " ?i " " ?i-index crlf))
                        """));
        // an outer loop of the same name, a parameter, a parameter changed by bind
        assertEquals(
                "outer 1|outer 2|9 4|x 1|y 2",
                run(
                        """
                        (loop-for-count (?j 1 2) do
                          (loop-for-count (?j 5 6) do (bind ?z ?j))
                          (printout t "outer " ?j crlf))
                        (deffunction g (?x) (loop-for-count (?x 1 2) do (bind ?z ?x)) ?x)
                        (deffunction h (?x) (bind ?x 4) (foreach ?x (create$ a b) (bind ?z ?x)) ?x)
                        (printout t (g 9) " " (h 9) crlf)
                        (foreach ?e (create$ x y)
                          (foreach ?e (create$ p q r) (bind ?z ?e))
                          (printout t ?e " " ?e-index crlf))
                        """));
        // a variable with no value before the loop has none after it
        assertTrue(
                error("(loop-for-count (?q 1 2) do (bind ?z 1)) (printout t ?q crlf)")
                        .contains("?q"));
    }

    @Test
    public void aLoopVariableLeavesARulesVariableAlone() {
        assertEquals(
                "7 8 1|7 8 5",
                run(
                        """
                        (deftemplate a (slot x))
                        (defrule r1 (a (x ?x)) =>
                          (loop-for-count (?x 7 8) do (printout t ?x " ")) (printout t ?x crlf))
                        (defrule r2 (declare (salience 10)) (a (x ?x)) =>
                          (bind ?x 5)
                          (loop-for-count (?x 7 8) do (printout t ?x " ")) (printout t ?x crlf))
                        (assert (a (x 1)))
                        (fire)
                        """));
    }

    @Test
    public void aLoopOnAWhileVariableEnds() {
        assertEquals(
                "3",
                org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                        java.time.Duration.ofSeconds(10),
                        () ->
                                run(
                                        """
                                        (bind ?c 0)
                                        (while (< ?c 3) do (bind ?c (+ ?c 1))
                                          (loop-for-count (?c 1 2) do (bind ?z ?c)))
                                        (printout t ?c crlf)
                                        """)));
    }

    // ---- 1.1: do-for-all-facts whose action retracts a fact

    @Test
    public void doForAllFactsWithARetractInItsAction() {
        assertEquals(
                "1 1|left 3",
                run(
                        """
                        (deftemplate a (slot x)) (deftemplate b (slot x))
                        (assert (a (x 1))) (assert (b (x 1))) (assert (b (x 2))) (assert (b (x 3)))
                        (do-for-all-facts ((?f a) (?g b)) TRUE
                          (printout t ?f:x " " ?g:x crlf) (retract ?f))
                        (printout t "left " (length$ (find-all-facts ((?f a b)) TRUE)) crlf)
                        """));
    }

    // ---- 1.2: delayed-do-for-all-facts skips a set with a retracted fact

    @Test
    public void delayedDoForAllFactsSkipsRetractedFacts() {
        assertEquals(
                "1 1|2 2",
                run(
                        """
                        (deftemplate a (slot x))
                        (assert (a (x 1))) (assert (a (x 2)))
                        (delayed-do-for-all-facts ((?f a) (?g a)) TRUE
                          (printout t ?f:x " " ?g:x crlf) (retract ?f))
                        """));
    }

    // ---- 1.3: a query variable named like the rule's fact variable

    @Test
    public void aQueryVariableNamedLikeTheRulesFactVariable() {
        assertEquals(
                "1 TRUE|1 5 2|gone 1 2",
                run(
                        """
                        (deftemplate a (slot x)) (deftemplate b (slot x))
                        (defrule r2 ?f <- (a (x ?g)) =>
                          (printout t (length$ (find-all-facts ((?f b)) (> ?f:x 2))) " "
                                      (any-factp ((?f b)) (eq ?f:x 5)) crlf)
                          (do-for-all-facts ((?f b)) TRUE (printout t ?f:x " "))
                          (printout t (fact-slot-value ?f x) crlf)
                          (do-for-all-facts ((?f b)) (> ?f:x 2) (retract ?f))
                          (printout t "gone " (length$ (find-all-facts ((?q b)) TRUE)) " "
                                      (fact-slot-value ?f x) crlf))
                        (assert (b (x 1))) (assert (b (x 5))) (assert (a (x 2)))
                        (fire)
                        """));
        // a variable the query used has no value after it
        assertTrue(
                error(
                                """
                                (deftemplate b (slot x))
                                (assert (b (x 1)))
                                (any-factp ((?v b)) TRUE)
                                (printout t ?v crlf)
                                """)
                        .contains("?v"));
    }

    // ---- 4.1: a derived template has the slots named like a temporal fact's attributes

    @Test
    public void aDerivedTemplateHasASlotNamedSource() {
        RuleBase base =
                new RuleBase()
                        .eval(
                                """
                                (defrule r (msg (source ?s) (text ?t)) =>
                                  (assert (note (validity ?s) (service-type ?t)))
                                  (assert-temporal (tick (n 1) (source x) (validity 5))))
                                """)
                        .deriveTemplates();
        String templates = base.derivedTemplates();
        assertTrue(templates.contains("(deftemplate msg (slot source) (slot text))"), templates);
        assertTrue(
                templates.contains("(deftemplate note (slot validity) (slot service-type))"),
                templates);
        // in an assert-temporal the names are the fact's attributes, not slots
        assertTrue(templates.contains("(deftemplate tick (slot n))"), templates);
        base.newEngine().close();
    }

    // ---- 4.2: a (clear) in the source leaves the derived templates

    @Test
    public void aClearInTheSourceLeavesTheDerivedTemplates(@TempDir Path dir) throws Exception {
        String source =
                """
                (clear)
                (defrule r (thing (x ?x)) => (printout t "thing " ?x crlf))
                (assert (thing (x 4)))
                (fire)
                """;
        Rete engine = new RuleBase().eval(source).deriveTemplates().newEngine();
        try {
            assertEquals(2, engine.getAllFacts().size());
        } finally {
            engine.close();
        }
        Path file = dir.resolve("rules.clp");
        Files.writeString(file, source);
        assertEquals(
                "thing 4", run("(derive-templates \"%s\") (batch \"%s\")".formatted(file, file)));
    }

    // ---- 4.3: deriving templates runs no configure step and no call with an effect

    @Test
    public void derivingTemplatesRunsNoConfigureStep() {
        AtomicInteger runs = new AtomicInteger();
        RuleBase base =
                new RuleBase()
                        .configure(
                                engine -> {
                                    runs.incrementAndGet();
                                    engine.declareObject(Account.class, "acct");
                                })
                        .eval(
                                """
                                (defrule r (acct (first ?f)) (thing (x ?x)) => (assert (seen (n ?x))))
                                """)
                        .deriveTemplates();
        base.derivedTemplates();
        assertEquals(0, runs.get());
        for (int i = 0; i < 2; i++) {
            Rete engine = base.newEngine();
            try {
                // the class the step declared is the template, not a derived one
                assertTrue(engine.findTemplate("acct").getSlot("last") != null);
                assertTrue(engine.findTemplate("thing") != null);
            } finally {
                engine.close();
            }
        }
        assertEquals(2, runs.get());
    }

    @Test
    public void derivingTemplatesWritesNoFile(@TempDir Path dir) throws Exception {
        Path saved = dir.resolve("saved.txt");
        Path rules = dir.resolve("rules.clp");
        Path more = dir.resolve("more.clp");
        Files.writeString(more, "(defrule m (other (y ?y)) => )");
        Files.writeString(
                rules,
                """
                (bind ?z (save-facts "%s"))
                (bind ?dir "%s")
                (batch (str-cat ?dir "/more.clp"))
                (defrule r (thing (x ?x)) => )
                """
                        .formatted(saved, dir));
        assertEquals(
                "TRUE",
                run(
                        """
                        (printout t (derive-templates "%s") crlf)
                        """
                                .formatted(rules)));
        assertTrue(!Files.exists(saved), "the scan ran save-facts");
        // a file named with a variable is still followed
        String templates =
                new RuleBase().load(rules.toString()).deriveTemplates().derivedTemplates();
        assertTrue(templates.contains("(deftemplate other (slot y))"), templates);
        assertTrue(templates.contains("(deftemplate thing (slot x))"), templates);
    }

    // ---- 3.4: a file is not opened as the terminal

    @Test
    public void aFileIsNotOpenedAsTheTerminal(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("out.txt");
        Files.writeString(file, "line");
        String printed =
                run(
                        """
                        (printout t (open "%s" t "w") crlf)
                        (printout t (open "%s" stdout "a") " " (open "%s" stdin "r") " "
                          (open "%s" nil "w") crlf)
                        (printout t "seen" crlf)
                        """
                                .formatted(file, file, file, file));
        assertTrue(printed.contains("t is not a name a file can be opened as"), printed);
        assertTrue(printed.contains("|FALSE|"), printed);
        assertTrue(printed.endsWith("|FALSE|seen"), printed);
        assertTrue(!printed.contains("TRUE"), printed);
        assertEquals("line", Files.readString(file));
    }

    // ---- 3.5: endless recursion through eval or batch is an error, not the end of the JVM

    @Test
    public void endlessEvalOrBatchIsAnError(@TempDir Path dir) throws Exception {
        assertTrue(
                error(
                                """
                                (deffunction ev (?n) (eval (str-cat "(ev " (+ ?n 1) ")")))
                                (ev 0)
                                """)
                        .contains("eval is nested"));
        Path self = dir.resolve("self.clp");
        // two calls: every level ends, or the second calls would never finish
        Files.writeString(self, "(batch \"%s\")\n(batch \"%s\")\n".formatted(self, self));
        assertTrue(error("(batch \"%s\")".formatted(self)).contains("batch is nested"));
        // the count starts again: the engine is as usable as before
        assertEquals("3", run("(printout t (eval \"(eval \\\"(+ 1 2)\\\")\") crlf)"));
    }

    // ---- 3.2: assert, duplicate and modify answer the fact's id as a number

    @Test
    public void assertDuplicateAndModifyAnswerTheFactId() {
        assertEquals(
                "2 TRUE FALSE TRUE|3 4 3|2 yes|2|f-1 (_initialFact)|f-2 (p (s 5) (f nil) )"
                        + "|f-4 (p (s 5) (f 2) )|for a total of 3|left 2",
                run(
                        """
                        (deftemplate p (slot s) (slot f))
                        (bind ?f (assert (p (s 5))))
                        (printout t ?f " " (integerp ?f) " " (stringp ?f) " " (eq ?f 2) crlf)
                        (bind ?h (duplicate ?f (s 3)))
                        (bind ?g (assert (p (s 7) (f ?f))))
                        (printout t ?h " " ?g " " (modify ?h (s 4)) crlf)
                        (printout t (assert (p (s 5)))
                          (if (assert (p (s 5))) then " yes" else " no") crlf)
                        (retract ?h)
                        (modify ?g (s 5))
                        (printout t (duplicate ?f (s 5)) crlf)
                        (facts)
                        (printout t "left " (length$ (find-all-facts ((?x p)) TRUE)) crlf)
                        """));
    }

    // ---- 3.3: save-facts writes a fact held in a slot so that load-facts reads it

    @Test
    public void aFactInASlotIsSavedAsItsId(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("facts.txt");
        assertEquals(
                "TRUE|TRUE|f-1 (_initialFact)|f-2 (p (s 5) (f nil) (m) )"
                        + "|f-3 (p (s 9) (f 2) (m 2 2) )|for a total of 3|5",
                run(
                        """
                        (deftemplate p (slot s) (slot f) (multislot m))
                        (defrule r ?x <- (p (s 5)) => (assert (p (s 9) (f ?x) (m ?x ?x))))
                        (assert (p (s 5)))
                        (fire)
                        (printout t (save-facts "%s") crlf)
                        (undefrule r)
                        (reset)
                        (printout t (load-facts "%s") crlf)
                        (facts)
                        (do-for-fact ((?q p)) (eq ?q:s 9)
                          (printout t (fact-slot-value ?q:f s) crlf))
                        """
                                .formatted(file, file)));
        assertEquals(
                "(p (s 5) (f nil) (m))|(p (s 9) (f 2) (m 2 2))",
                Files.readString(file).strip().replace(System.lineSeparator(), "|"));
    }

    // ---- 5.1: a primitive array given to assertFact or modifyFact is a list

    @Test
    public void aPrimitiveArrayIsAMultislotsValue() throws Exception {
        Rete engine = new Rete();
        try {
            engine.loadRuleset(
                    new java.io.ByteArrayInputStream(
                            "(deftemplate p (slot id) (multislot items))"
                                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            org.morendo.rete.Fact fact =
                    engine.assertFact("p", java.util.Map.of("id", 1, "items", new int[] {1, 2}));
            assertEquals(java.util.List.of(1, 2), engine.getFactValues("p").get(0).get("items"));
            engine.modifyFact(fact, java.util.Map.of("items", new double[] {1.5, 2.5, 3.5}));
            assertEquals(
                    java.util.List.of(1.5, 2.5, 3.5),
                    engine.getFactValues("p").get(0).get("items"));
            engine.modifyFact(fact, java.util.Map.of("items", new boolean[0]));
            assertEquals(java.util.List.of(), engine.getFactValues("p").get(0).get("items"));
        } finally {
            engine.close();
        }
    }

    // ---- 1.4: a fact-set query inside a pattern's predicate

    @Test
    public void aFactSetQueryInAPatternsPredicate() {
        assertEquals(
                "r4 1|r4 2|r5 1 3|r5 2 3",
                run(
                        """
                        (deftemplate a (slot x)) (deftemplate b (slot x)) (deftemplate c (slot x))
                        (defrule r4 (declare (salience 200))
                          (a (x ?x&:(any-factp ((?q b)) (> ?q:x ?x))))
                          => (printout t "r4 " ?x crlf))
                        (defrule r5 (c (x ?y))
                          (a (x ?x&:(any-factp ((?q b)) (and (> ?q:x ?x) (eq ?q:x ?y)))))
                          => (printout t "r5 " ?x " " ?y crlf))
                        (assert (b (x 3))) (assert (c (x 3)))
                        (assert (a (x 2))) (assert (a (x 1))) (assert (a (x 5)))
                        (fire)
                        """));
    }

    // ---- 1.5: a variable over two templates visits them template by template

    @Test
    public void aTwoTemplateVariableGoesTemplateByTemplate() {
        assertEquals(
                "a2 a3 b1 |b1 a2 a3 |3",
                run(
                        """
                        (deftemplate a (slot x)) (deftemplate b (slot x))
                        (assert (b (x b1))) (assert (a (x a2))) (assert (a (x a3)))
                        (do-for-all-facts ((?f a b)) TRUE (printout t ?f:x " "))
                        (printout t "|")
                        (do-for-all-facts ((?f b a)) TRUE (printout t ?f:x " "))
                        (printout t "|" (fact-index (nth$ 1 (find-fact ((?f a b)) TRUE))) crlf)
                        """));
    }

    // ---- 2.2: break outside a loop

    @Test
    public void breakOutsideALoopIsAnError() {
        // refused when it is defined, as in CLIPS, in a branch too
        assertEquals(
                "The function f8 was not defined: break: not inside a loop|done",
                run(
                        """
                        (deffunction f8 (?x) (if (> ?x 100) then (break)) ?x)
                        (printout t "done" crlf)
                        """));
        assertThrows(
                RuntimeException.class,
                () -> new RuleBase().eval("(deffunction f8 () (break) 5)").newEngine());
        // a rule too: the break ended its actions
        String refused =
                run(
                        """
                        (deftemplate a (slot x))
                        (defrule r (a (x ?x)) => (if (> ?x 1) then (break)) (printout t ?x crlf))
                        (defrule ok (a (x ?x)) =>
                          (foreach ?e (create$ 1 2 3) (if (> ?e ?x) then (break)) (printout t ?e))
                          (do-for-all-facts ((?f a)) TRUE (break))
                          (printout t crlf))
                        (assert (a (x 2)))
                        (fire)
                        """);
        assertTrue(refused.contains("Rule r was not added"), refused);
        assertTrue(refused.contains("break: not inside a loop"), refused);
        assertTrue(refused.endsWith("|12"), refused);
        // built at run time, where no definition is checked
        assertTrue(
                error("(deffunction f9 () (eval \"(break)\") 5) (f9)")
                        .contains("break: not inside a loop, in the function f9"));
        assertTrue(error("(progn (break) 5)").contains("break: not inside a loop"));
        assertTrue(error("(return 5)").contains("return: not inside a function"));
        // inside a loop, and a return through a loop, as before
        assertEquals(
                "1 2 7",
                run(
                        """
                        (deffunction g () (loop-for-count (?i 1 5) do
                            (if (> ?i 2) then (break)) (printout t ?i " ")) 7)
                        (deffunction h () (while TRUE do (return 7)) 8)
                        (printout t (g) crlf)
                        (if (neq (h) 7) then (printout t "wrong" crlf))
                        """));
    }

    // ---- 3.6: topology-cost of an or rule, an unknown rule, a rule of another module

    @Test
    public void topologyCostOfAnOrRule() {
        String printed =
                run(
                        """
                        (deftemplate person (slot age)) (deftemplate acct (slot bal))
                        (defrule c4 (or (person (age 1)) (acct (bal 2))) (person (age ?k)) => )
                        (topology-cost c4)
                        (printout t "all" crlf)
                        (topology-cost-all)
                        (defmodule M)
                        (defrule c6 (person (age 3)) => )
                        (focus MAIN)
                        (topology-cost M::c6)
                        """);
        String[] parts = printed.split("\\|all\\|");
        assertTrue(parts[0].startsWith("c4&1 ") && parts[0].contains("|c4&2 "), printed);
        assertTrue(parts[1].startsWith(parts[0]), printed);
        assertTrue(printed.contains("|c6 "), printed);
        assertTrue(error("(topology-cost nosuch)").contains("no rule named nosuch"));
    }

    // ---- 3.7: too few arguments is an error, as in CLIPS

    @Test
    public void tooFewArgumentsIsAnError() {
        for (String call :
                List.of(
                        "(- 5)",
                        "(+ 1)",
                        "(* 2)",
                        "(/ 2)",
                        "(> 1)",
                        "(>= 5)",
                        "(< 1)",
                        "(<= 5)",
                        "(eq a)",
                        "(neq a)",
                        "(= 1)",
                        "(<> 1)",
                        "(str-cat)",
                        "(sym-cat)",
                        "(lowcase)",
                        "(upcase)",
                        "(upcase a b)")) {
            assertTrue(error("(printout t " + call + " crlf)").contains("expected"), call);
        }
        assertEquals(
                "-5 3 TRUE a A",
                run(
                        """
                        (printout t (- 0 5) " " (+ 1 2) " " (> 2 1) " " (str-cat a) " " (upcase a)
                          crlf)
                        """));
    }

    // ---- 4.4: (initial-fact) gets no derived template

    @Test
    public void initialFactGetsNoDerivedTemplate() {
        RuleBase base =
                new RuleBase()
                        .eval("(defrule q (initial-fact) (thing (x 1)) => )")
                        .deriveTemplates();
        assertEquals("(deftemplate thing (slot x))", base.derivedTemplates().strip());
        // refused, as without the derivation
        assertThrows(RuntimeException.class, base::newEngine);
    }

    // ---- 4.5: a slot read in a test condition; an extra slot that is not a name

    @Test
    public void derivedTemplatesSmallGaps() {
        String templates =
                new RuleBase()
                        .eval(
                                """
                                (defrule r ?f <- (thing (x ?x)) (test (> (fact-slot-value ?f w) 1))
                                  (test (> ?f:v 1)) => )
                                """)
                        .deriveTemplates("id")
                        .derivedTemplates();
        assertEquals("(deftemplate thing (slot x) (slot w) (slot v) (slot id))", templates.strip());
        assertThrows(IllegalArgumentException.class, () -> new RuleBase().deriveTemplates("a b"));
        assertThrows(IllegalArgumentException.class, () -> new RuleBase().deriveTemplates(""));
    }

    // ---- 5.2: odd values in assertFact and modifyFact

    @Test
    public void oddValuesInTheMapApi() throws Exception {
        Rete engine = new Rete();
        try {
            engine.loadRuleset(
                    new java.io.ByteArrayInputStream(
                            "(deftemplate p (slot id) (multislot items))"
                                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            java.util.Map<String, Object> values = new java.util.HashMap<>();
            values.put("id", 1);
            values.put("items", null);
            org.morendo.rete.Fact fact = engine.assertFact("p", values);
            // null for a multislot is the empty list, in both calls
            assertEquals(java.util.List.of(), engine.getFactValues("p").get(0).get("items"));
            engine.modifyFact(fact, java.util.Map.of("items", List.of(1)));
            engine.modifyFact(fact, values);
            assertEquals(java.util.List.of(), engine.getFactValues("p").get(0).get("items"));
            // a list for a single slot, an empty one too
            for (Object list : List.of(List.of(), List.of(1, 2), new int[0])) {
                assertThrows(
                        IllegalArgumentException.class,
                        () -> engine.assertFact("p", java.util.Map.of("id", list)));
                assertThrows(
                        IllegalArgumentException.class,
                        () -> engine.modifyFact(fact, java.util.Map.of("id", list)));
            }
            // a list or a map inside a list
            for (Object inner : List.of(List.of(1), java.util.Map.of("a", 1), new int[] {1})) {
                assertThrows(
                        IllegalArgumentException.class,
                        () -> engine.assertFact("p", java.util.Map.of("items", List.of(inner))));
            }
            assertThrows(
                    IllegalArgumentException.class,
                    () -> engine.assertFact(null, java.util.Map.of("id", 1)));
            assertEquals(1, engine.getFactValues("p").size());
        } finally {
            engine.close();
        }
    }

    // ---- 5.3: the two forms of loadRuleset, as documented

    @Test
    public void loadRulesetFromAFileGoesOnFromAStreamThrows(@TempDir Path dir) throws Exception {
        String source = "(printout t before crlf) (nosuchfn 1) (printout t after crlf)";
        Path file = dir.resolve("r.clp");
        Files.writeString(file, source);
        Rete engine = new Rete();
        try {
            java.io.StringWriter out = new java.io.StringWriter();
            engine.addPrintWriter("test", out);
            assertTrue(!engine.loadRuleset(file.toString()));
            assertTrue(out.toString().contains("after"), out.toString());
            out.getBuffer().setLength(0);
            assertThrows(
                    RuntimeException.class,
                    () ->
                            engine.loadRuleset(
                                    new java.io.ByteArrayInputStream(
                                            source.getBytes(
                                                    java.nio.charset.StandardCharsets.UTF_8))));
            assertTrue(!out.toString().contains("after"), out.toString());
        } finally {
            engine.close();
        }
    }

    // ---- 5.4: loading into a closed engine

    @Test
    public void aClosedEngineSaysSo(@TempDir Path dir) throws Exception {
        Rete engine = new Rete();
        engine.close();
        Path file = dir.resolve("r.clp");
        Files.writeString(file, "(deftemplate p (slot a))");
        for (org.junit.jupiter.api.function.Executable load :
                List.<org.junit.jupiter.api.function.Executable>of(
                        () -> engine.build("(deftemplate p (slot a))"),
                        () -> engine.loadRuleset(file.toString()),
                        () ->
                                engine.loadRuleset(
                                        new java.io.ByteArrayInputStream(new byte[] {'(', ')'})))) {
            assertEquals(
                    "the engine is closed",
                    assertThrows(IllegalStateException.class, load).getMessage());
        }
    }

    // ---- 1.6: the same variable twice in a fact-set query

    @Test
    public void aQueryVariableIsDeclaredOnce() {
        String printed =
                run(
                        """
                        (deftemplate a (slot x))
                        (assert (a (x 1)))
                        (printout t (any-factp ((?f a) (?f a)) TRUE) crlf)
                        (printout t (any-factp ((?f a) (?g a)) TRUE) crlf)
                        """);
        assertTrue(printed.contains("the variable ?f is used twice"), printed);
        assertTrue(printed.endsWith("|TRUE") && !printed.contains("TRUE|"), printed);
    }

    // ---- 2.3: a deffunction's parameters and variables, checked when it is defined

    @Test
    public void aDeffunctionsVariablesAreChecked() {
        String[][] refused = {
            {"(deffunction f (?x ?x) ?x)", "the parameter ?x is named twice"},
            {"(deffunction f ($?a ?b) ?b)", "no parameter may follow the wildcard parameter $?a"},
            {"(deffunction f (?a) ?n)", "variable ?n is unbound"},
            {"(deffunction f (?a) (loop-for-count (?i 1 3) do 1) ?i)", "variable ?i is unbound"},
            {
                "(deffunction f (?a) (loop-for-count (?i 1 3) do (bind ?i 5)))",
                "the loop variable ?i cannot be given another value"
            },
            {
                "(deffunction f (?a) (foreach ?e (create$ 1) (bind ?e-index 5)))",
                "the loop variable ?e-index cannot be given another value"
            },
            {
                "(deffunction f (?a) (progn$ (?e (create$ 1)) (bind ?e 5)))",
                "the loop variable ?e cannot be given another value"
            },
        };
        for (String[] each : refused) {
            assertEquals("The function f was not defined: " + each[1], run(each[0]), each[0]);
        }
        // accepted, as in CLIPS: a bind anywhere in the body, loop and query variables in place
        assertEquals(
                "1 3 x1 2 TRUE",
                run(
                        """
                        (deftemplate a (slot x))
                        (assert (a (x 2)))
                        (deffunction f4 (?a) (if (> ?a 0) then (bind ?n 1)) ?n)
                        (deffunction f5 (?a $?rest) (bind ?a 3) ?a)
                        (deffunction f6 (?a)
                          (bind ?s "")
                          (foreach ?e (create$ x) (bind ?s (str-cat ?s ?e ?e-index)))
                          (progn$ (?p (create$ y)) (bind ?q ?p-index))
                          (loop-for-count (?i 1 2) do (bind ?q ?i))
                          (do-for-all-facts ((?f a)) (eq ?f:x ?a) (bind ?q ?f:x))
                          (str-cat ?s " " ?q " " (any-factp ((?f a)) (> ?f:x ?*g*))))
                        (defglobal ?*g* = 1)
                        (printout t (f4 1) " " (f5 1 2 3) " " (f6 2) crlf)
                        """));
    }

    @Test
    public void aRulesActionVariablesAreChecked() {
        for (String[] each :
                new String[][] {
                    {"(printout t ?n)", "variable ?n is unbound in the actions of r"},
                    {
                        "(loop-for-count (?x 1 3) do (bind ?x 2))",
                        "the loop variable ?x cannot be given another value in the actions of r"
                    }
                }) {
            assertTrue(
                    error("(deftemplate a (slot x)) (defrule r (a (x ?x)) => " + each[0] + ")")
                            .contains(each[1]),
                    each[0]);
        }
        assertEquals(
                "2 3 2",
                run(
                        """
                        (deftemplate a (slot x))
                        (defrule r ?f <- (a (x ?x)) =>
                          (printout t ?x " ") (bind ?x 3) (bind ?n ?x) (printout t ?n " " ?f:x crlf))
                        (assert (a (x 2)))
                        (fire)
                        """));
    }

    @Test
    public void loopsCheckWhatTheyAreGiven() {
        assertTrue(error("(foreach ?x 5 (printout t ?x))").contains("foreach: expected a list"));
        assertTrue(error("(progn$ (?x abc) (printout t ?x))").contains("progn$: expected a list"));
        for (String range : List.of("(?i 1.5 3)", "(?i 1 abc)", "2.5", "abc")) {
            assertTrue(
                    error("(loop-for-count " + range + " do (printout t x))")
                            .contains("loop-for-count: expected a whole number"),
                    range);
        }
        assertEquals(
                "12xx",
                run(
                        "(loop-for-count (?i 1 2.0) do (printout t ?i))"
                                + " (loop-for-count 2 do (printout t x)) (printout t crlf)"));
    }

    // ---- 3.7: the wrong type of argument

    @Test
    public void theWrongTypeOfArgumentIsAnError() {
        for (String call :
                List.of(
                        "(integer abc)",
                        "(float abc)",
                        "(first$ abc)",
                        "(rest$ abc)",
                        "(nth$ 1 abc)",
                        "(member$ a b)",
                        "(subseq$ abc 1 1)",
                        "(insert$ abc 1 x)",
                        "(delete$ abc 1 1)",
                        "(replace$ abc 1 1 x)",
                        "(sub-string a b \"abc\")",
                        "(sub-string 1 2)",
                        "(add-hours 2)",
                        "(eq-day)",
                        "(before (now))",
                        "(within-seconds 1 (now))",
                        "(before nil (now))",
                        "(+ 1 a)")) {
            assertThrows(RuntimeException.class, () -> run("(printout t " + call + " crlf)"), call);
        }
        assertTrue(
                error("(deftemplate acct (slot bal)) (set-distinct-count acct bal -3)")
                        .contains("expected a count of 0 or more"));
        assertTrue(error("(printout t (before nil (now)))").contains("expected a time, got nil"));
        assertTrue(error("(printout t (nth$ 1 abc))").contains("nth$: expected a list, not abc"));
        // the argument is evaluated once
        assertEquals(
                "x1",
                run(
                        """
                        (deffunction noisy () (printout t "x") (create$ 1 2))
                        (printout t (nth$ 1 (noisy)) crlf)
                        """));
        // what stays: a list of one, nil as the empty list, a string holding a number
        assertEquals(
                "a () 2 12 1.5 8 FALSE",
                run(
                        """
                        (printout t (nth$ 1 (create$ a)) " " (rest$ (create$)) " "
                          (member$ a (create$ b a)) " " (integer "12") " " (float "1.5") " "
                          (+ "3" 5) " " (within-seconds 1 nil (now)) crlf)
                        """));
    }

    // ---- 3.8: numbers no double holds are equal only when they are the same number

    @Test
    public void numbersPastADoublesPrecisionCompareExactly() {
        assertEquals(
                "FALSE FALSE TRUE TRUE TRUE TRUE FALSE TRUE|big 1|fine 1",
                run(
                        """
                        (printout t (= 1e400 1e401) " "
                          (= 0.1234567890123456789 0.12345678901234568) " "
                          (= 1e400 1e400) " " (= 1 1.0) " " (= 0.5 0.50) " "
                          (= 12345678901234567890 12345678901234567890.0) " "
                          (= 12345678901234567890 12345678901234567891) " "
                          (neq 1e400 1e401) crlf)
                        (deftemplate n (slot v) (slot k))
                        (defrule big (n (v 1e400) (k ?k)) => (printout t "big " ?k crlf))
                        (defrule fine (declare (salience 10))
                          (n (v ?v) (k ?k)) (n (v ?v) (k ?j&~?k)) (test (< ?k ?j))
                          => (printout t "fine " ?k crlf))
                        (assert (n (v 1e400) (k 1)))
                        (assert (n (v 1e401) (k 2)))
                        (assert (n (v 0.1234567890123456789) (k 1)))
                        (assert (n (v 0.12345678901234568) (k 2)))
                        (assert (n (v 0.1234567890123456789000) (k 3)))
                        (fire)
                        """));
    }

    // ---- 3.9: messages that say what is wrong

    @Test
    public void errorsSayWhatIsWrong() {
        String[][] cases = {
            {"(loop-for-count abc do 1)", "loop-for-count: expected a whole number, not abc"},
            {"(nth$ abc (create$ a))", "expected a number, got abc"},
            {"(subseq$ (create$ a) x 1)", "expected a number, got x"},
            {"(sub-string 1 abc \"abc\")", "sub-string"},
            {"(random a b)", "expected a number, got a"},
            {"(before \"x\" 1)", "expected a time, got \"x\""},
            {"(before nil (now))", "expected a time, got nil"},
            {"(eval (create$ a b))", "eval: expected a string, not a list"},
        };
        for (String[] each : cases) {
            assertTrue(error(each[0]).contains(each[1]), each[0] + ": " + error(each[0]));
        }
    }

    // ---- 1.2, related: a slot of a retracted fact

    @Test
    public void aSlotOfARetractedFactIsAnError() {
        String rules = "(deftemplate a (slot x)) (assert (a (x 1))) ";
        assertTrue(
                error(rules + "(do-for-fact ((?f a)) TRUE (retract ?f) (printout t ?f:x crlf))")
                        .contains("the fact f-2 has been retracted"));
        assertTrue(
                error(
                                rules
                                        + "(defrule r ?f <- (a) => (retract ?f)"
                                        + " (printout t (fact-slot-value ?f x) crlf)) (fire)")
                        .contains("the fact f-2 has been retracted"));
        // an id that names no fact, as documented; a modified fact is the fact now
        assertEquals(
                "FALSE 7",
                run(
                        rules
                                + "(printout t (fact-slot-value 99 x) \" \")"
                                + "(do-for-fact ((?f a)) TRUE (modify ?f (x 7))"
                                + " (printout t ?f:x crlf))"));
    }

    // ---- 3.2, related: duplicate and modify with no slot

    @Test
    public void duplicateAndModifyWithNoSlot() {
        assertEquals(
                "2 2 1|2 2",
                run(
                        """
                        (deftemplate a (slot x))
                        (bind ?f (assert (a (x 1))))
                        (printout t (duplicate ?f) " " (modify ?f) " "
                          (length$ (find-all-facts ((?q a)) TRUE)) crlf)
                        (defrule r ?g <- (a (x 1)) => (printout t (duplicate ?g) " " (modify ?g) crlf))
                        (fire)
                        """));
    }

    // ---- 5.2, related: a bean's array property that is null

    @Test
    public void aBeansNullArrayIsTheEmptyList() throws Exception {
        Rete engine = new Rete();
        try {
            java.io.StringWriter out = new java.io.StringWriter();
            engine.addPrintWriter("test", out);
            engine.declareObject(woolfel.examples.model.GroupTransaction.class, "gt");
            engine.loadRuleset(
                    new java.io.ByteArrayInputStream(
                            """
                            (defrule r (gt (accountIds $?t)) => (printout t (length$ ?t) crlf))
                            (defrule e (gt (accountIds)) => (printout t "empty" crlf))
                            """
                                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            woolfel.examples.model.GroupTransaction none =
                    new woolfel.examples.model.GroupTransaction();
            woolfel.examples.model.GroupTransaction two =
                    new woolfel.examples.model.GroupTransaction();
            two.setAccountIds(new String[] {"a", "b"});
            engine.assertObject(none, null, false, true);
            engine.assertObject(two, null, false, true);
            engine.fire();
            assertTrue(
                    java.util.Set.of(out.toString().strip().split("\\R"))
                            .containsAll(java.util.Set.of("0", "2", "empty")),
                    out.toString());
        } finally {
            engine.close();
        }
    }

    // ---- 7.1: a very long line piped into the shell

    @Test
    public void theShellTakesAVeryLongPipedLine(@TempDir Path dir) throws Exception {
        Path input = dir.resolve("big.clp");
        StringBuilder list = new StringBuilder("(printout t (length$ (create$");
        for (int i = 0; i < 150000; i++) {
            list.append(' ').append(i);
        }
        Files.writeString(input, list + ")) crlf)\n(printout t \"done\" crlf)");
        Path output = dir.resolve("out.txt");
        // the classes the tests run with: the launcher gives them to a class loader of its own
        String classPath = System.getProperty("java.class.path");
        if (getClass().getClassLoader() instanceof java.net.URLClassLoader loader) {
            StringBuilder paths = new StringBuilder();
            for (java.net.URL url : loader.getURLs()) {
                paths.append(Path.of(url.toURI())).append(java.io.File.pathSeparator);
            }
            classPath = paths + classPath;
        }
        Process shell =
                new ProcessBuilder(
                                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                                "-Xmx256m",
                                "-cp",
                                classPath,
                                "org.morendo.Morendo",
                                "-shell")
                        .redirectInput(input.toFile())
                        .redirectErrorStream(true)
                        .redirectOutput(output.toFile())
                        .start();
        try {
            assertTrue(shell.waitFor(120, java.util.concurrent.TimeUnit.SECONDS), "still running");
        } finally {
            shell.destroyForcibly();
        }
        String printed = Files.readString(output);
        assertEquals(0, shell.exitValue(), printed);
        // the editor copied its buffer for every character: OutOfMemoryError
        assertTrue(printed.contains("Morendo> 150000"), printed);
        assertTrue(printed.strip().endsWith("Morendo> done"), printed);
    }
}
