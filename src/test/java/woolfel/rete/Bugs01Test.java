package woolfel.rete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.morendo.rete.Rete;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;

/** Regression tests for the defects listed in the bug analysis of December 2026 (Bugs-01). */
public class Bugs01Test {

    /** Runs CLIPS text in a fresh engine and returns what it printed, lines joined by '|'. */
    static String run(String clips) {
        Rete engine = new Rete();
        try {
            StringWriter out = new StringWriter();
            engine.addPrintWriter("test", out);
            engine.loadRuleset(new ByteArrayInputStream(clips.getBytes(StandardCharsets.UTF_8)));
            return out.toString().strip().replace(System.lineSeparator(), "|");
        } finally {
            engine.close();
        }
    }

    // ---- 9: bind with a variable as its value

    @Test
    public void bindCopiesAVariable() {
        assertEquals("1", run("(bind ?a 1) (bind ?b ?a) (printout t ?b crlf)"));
        assertEquals(
                "3",
                run(
                        """
                        (deftemplate p (slot x))
                        (defrule r (p (x ?x)) => (bind ?y ?x) (printout t ?y crlf))
                        (assert (p (x 3)))
                        (fire)
                        """));
        assertEquals("5", run("(deffunction f (?a) (bind ?w ?a) ?w) (printout t (f 5) crlf)"));
        assertEquals("3", run("(bind ?l a b c) (printout t (length$ ?l) crlf)"));
    }

    // ---- 11: RHS variables keep the values the rule matched

    @Test
    public void rhsVariablesKeepMatchedValuesAfterModify() {
        assertEquals(
                "old x=1 y=old|f-1 (_initialFact)|f-2 (p (x 10) (y new) )|for a total of 2",
                run(
                        """
                        (deftemplate p (slot x) (slot y))
                        (defrule r ?f <- (p (x ?x&:(< ?x 5)) (y ?y))
                          => (modify ?f (x 10) (y new)) (printout t "old x=" ?x " y=" ?y crlf))
                        (assert (p (x 1) (y old)))
                        (fire)
                        (facts)
                        """));
    }

    @Test
    public void counterRuleSeesTheMatchedValue() {
        assertEquals(
                "cnt 0|cnt 1|cnt 2",
                run(
                        """
                        (deftemplate p (slot n))
                        (defrule cnt ?f <- (p (n ?n&:(< ?n 3)))
                          => (modify ?f (n (+ ?n 1))) (printout t "cnt " ?n crlf))
                        (assert (p (n 0)))
                        (fire)
                        """));
    }

    @Test
    public void modifyTwiceAndRetractAfterModifyReachTheLiveFact() {
        assertEquals(
                "f-2 (p (x 3) (y 2) )|for a total of 2|gone|for a total of 1",
                run("""
                (deftemplate p (slot x) (slot y))
                (deftemplate go (slot n))
                (defrule r ?f <- (p (x 1)) (go (n 1))
                  => (modify ?f (x 2)) (modify ?f (x 3) (y 2)))
                (assert (p (x 1) (y 0)))
                (assert (go (n 1)))
                (fire)
                (retract 3)
                (facts)
                (defrule k ?f <- (p (x 3)) => (modify ?f (y 9)) (retract ?f)
                  (printout t "gone" crlf))
                (fire)
                (facts)
                """)
                        .replace("f-1 (_initialFact)|", ""));
    }

    @Test
    public void bindValuesDoNotLeakIntoTheNextFiring() {
        String first =
                """
                (deftemplate p (slot x))
                (defrule r (p (x ?x))
                  => (if (eq ?x 1) then (bind ?v hello))
                     (printout t ?x " v=" ?v crlf))
                (assert (p (x 1)))
                (fire)
                """;
        assertEquals("1 v=hello", run(first));
        // the second firing has no ?v, which is an error, as in CLIPS
        RuntimeException e =
                assertThrows(
                        RuntimeException.class, () -> run(first + "(assert (p (x 2)))\n(fire)\n"));
        assertTrue(e.getMessage().contains("?v is unbound"), e.getMessage());
    }

    // ---- 17: CLIPS truth in and/or/not/if/test

    @Test
    public void andOrNotIfUseClipsTruth() {
        assertEquals(
                "FALSE TRUE TRUE FALSE|FALSE yes yes",
                run(
                        """
                        (bind ?d FALSE)
                        (bind ?x 5)
                        (printout t (and FALSE) " " (or TRUE) " " (and ?x TRUE) " " (or ?d FALSE) crlf)
                        (printout t (not ?x) " "
                          (if (str-index "a" "abc") then yes else no) " "
                          (if ?x then yes else no) crlf)
                        """));
        assertEquals(
                "pos 3",
                run(
                        """
                        (deftemplate w (slot s))
                        (defrule r (w (s ?s)) (test (str-index "c" ?s))
                          => (printout t "pos " (str-index "c" ?s) crlf))
                        (assert (w (s "abc")))
                        (assert (w (s "xyz")))
                        (fire)
                        """));
    }

    // ---- 18: string functions given a nested call

    @Test
    public void stringFunctionsReadACallsFirstValue() {
        assertEquals(
                "3|AB|2|bc",
                run(
                        """
                        (printout t (str-length (str-cat "ab" "c")) crlf)
                        (printout t (upcase (str-cat "a" "b")) crlf)
                        (printout t (str-index "b" (str-cat "a" "b")) crlf)
                        (bind ?s "abc")
                        (printout t (sub-string 2 (str-length ?s) ?s) crlf)
                        """));
    }

    // ---- 24: sub-string, create$, number-like strings

    @Test
    public void subStringIsOneBasedAndInclusive() {
        assertEquals(
                "bcd|a|bc|ab||",
                run(
                        """
                        (printout t (sub-string 2 4 "abcdef") crlf)
                        (printout t (sub-string 1 1 "abc") crlf)
                        (printout t (sub-string 2 10 "abc") crlf)
                        (printout t (sub-string 0 2 "abc") crlf)
                        (printout t (sub-string 3 1 "abc") "|" crlf)
                        """));
    }

    @Test
    public void createMixesTypesAndFlattens() {
        assertEquals(
                "(a 1)|3|a b c|b",
                run(
                        """
                        (printout t (create$ a 1) crlf)
                        (printout t (length$ (create$ (create$ a b) c)) crlf)
                        (printout t (implode$ (create$ (create$ a b) c)) crlf)
                        (printout t (nth$ 2 (create$ (create$ a b) c)) crlf)
                        """));
    }

    @Test
    public void numberLikeStringsStayStrings() {
        assertEquals(
                "007|02134|02134|8",
                run(
                        """
                        (printout t "007" crlf)
                        (printout t (str-cat "02134") crlf)
                        (defglobal ?*zip* = "02134")
                        (printout t ?*zip* crlf)
                        (printout t (+ "3" 5) crlf)
                        """));
    }

    // ---- 19: an Error in a command must not kill the router thread

    @Test
    public void routerSurvivesLexicalErrorsAndStackOverflow() throws Exception {
        java.nio.file.Path bad = java.nio.file.Files.createTempFile("morendo-bad", ".clp");
        java.nio.file.Files.writeString(bad, "(printout t \"abc)\n");
        Rete engine = new Rete();
        try {
            org.morendo.messagerouter.StringChannel channel =
                    engine.getMessageRouter().openChannel("bugs01");
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                    java.time.Duration.ofSeconds(60),
                    () -> {
                        channel.executeCommand(
                                "(batch \"" + bad.toString().replace("\\", "/") + "\")", true);
                        channel.executeCommand("(deffunction inf (?n) (inf ?n))", true);
                        channel.executeCommand("(inf 1)", true);
                        channel.executeCommand("(+ 1 2)", true);
                    });
            java.util.List<org.morendo.messagerouter.MessageEvent> events =
                    new java.util.ArrayList<>();
            channel.fillEventList(events);
            boolean sawThree = false;
            for (org.morendo.messagerouter.MessageEvent event : events) {
                if (event.getType() == org.morendo.messagerouter.MessageEvent.Type.RESULT
                        && event.getMessage() instanceof org.morendo.rete.ReturnVector rv
                        && rv.size() > 0
                        && "3".equals(String.valueOf(rv.firstReturnValue().getValue()))) {
                    sawThree = true;
                }
            }
            org.junit.jupiter.api.Assertions.assertTrue(sawThree, "the router still answers");
        } finally {
            engine.close();
            java.nio.file.Files.deleteIfExists(bad);
        }
    }

    // ---- 15: undefrule

    @Test
    public void undefruleLeavesSharedNodesAndStopsEveryKindOfRule() {
        assertEquals(
                "keep 1|keep 2|keep 1|drop again 1",
                run(
                        """
                        (deftemplate a (slot x))
                        (deftemplate b (slot x))
                        (defrule keep (a (x ?x)) => (printout t "keep " ?x crlf))
                        (defrule drop (a (x ?x)) (b (x ?x)) => (printout t "drop" crlf))
                        (undefrule drop)
                        (assert (a (x 1)))
                        (assert (b (x 1)))
                        (fire)
                        (defrule n (not (a (x 7))) => (printout t "none" crlf))
                        (defrule e (exists (b (x 1))) => (printout t "exists" crlf))
                        (undefrule n)
                        (undefrule e)
                        (reset)
                        (assert (a (x 2)))
                        (assert (b (x 1)))
                        (fire)
                        (defrule drop (a (x ?x)) (b (x ?x))
                          => (printout t "drop again " ?x crlf))
                        (assert (a (x 1)))
                        (fire)
                        """));
    }

    // ---- 16: redefinition replaces

    @Test
    public void aRuleRedefinitionReplacesTheOldRule() {
        assertEquals(
                "two 1|three 2|three 1|three 4|three 3|plain s",
                run(
                        """
                        (deftemplate p (slot x))
                        (defrule r (p (x ?x)) => (printout t "one " ?x crlf))
                        (assert (p (x 1)))
                        (defrule r (p (x ?x)) => (printout t "two " ?x crlf))
                        (fire)
                        (defrule MAIN::r (p (x ?x)) => (printout t "three " ?x crlf))
                        (assert (p (x 2)))
                        (fire)
                        (defrule s (or (p (x 3)) (p (x 4))) => (printout t "or" crlf))
                        (defrule s (p (x 3)) => (printout t "plain s" crlf))
                        (assert (p (x 3)))
                        (assert (p (x 4)))
                        (fire)
                        """));
    }

    @Test
    public void templateAndDeffunctionRedefinitions() {
        assertEquals(
                "Cannot redefine deftemplate t1 while it is in use.|f=2|"
                        + "Cannot redefine the built-in function str-cat|ab|"
                        + "f-1 (t1 (a 1) (b 2) )|for a total of 1",
                run("""
                (deftemplate t1 (slot a))
                (deftemplate t1 (slot a) (slot b))
                (assert (t1 (a 1) (b 2)))
                (deftemplate t1 (slot a))
                (deftemplate t1 (slot a) (slot b))
                (deffunction f () 1)
                (deffunction f () 2)
                (printout t "f=" (f) crlf)
                (deffunction str-cat (?a) 1)
                (printout t (str-cat a b) crlf)
                (facts)
                """)
                        .replace("f-0 (_initialFact)|", "")
                        .replace("f-1 (_initialFact)|", "")
                        .replace("f-2 (t1", "f-1 (t1")
                        .replace("total of 2", "total of 1"));
    }

    // ---- 23: module names and qualified template names

    @Test
    public void qualifiedPatternsAndLowerCaseModules() {
        assertEquals(
                "r1 item|acct r 2|main item 5",
                run(
                        """
                        (deftemplate item (slot x))
                        (deftemplate other (slot y))
                        (defrule r1 (MAIN::item (x 1)) => (printout t "r1 item" crlf))
                        (defrule r2 (item (x 5)) => (printout t "main item 5" crlf))
                        (assert (other (y 1)))
                        (fire)
                        (assert (item (x 1)))
                        (fire)
                        (defmodule acct)
                        (deftemplate u (slot a))
                        (defrule acct::r (u (a ?x))
                          => (printout t "acct r " ?x crlf) (assert (item (x 5))))
                        (assert (u (a 2)))
                        (fire)
                        (set-focus MAIN)
                        (fire)
                        """));
    }

    @Test
    public void aRuleThatFailsToCompileLeavesNothingBehind() {
        Rete engine = new Rete();
        try {
            StringWriter out = new StringWriter();
            engine.addPrintWriter("test", out);
            engine.loadRuleset(
                    new ByteArrayInputStream(
                            "(deftemplate item (slot x)) (assert (item (x 5)))"
                                    .getBytes(StandardCharsets.UTF_8)));
            org.junit.jupiter.api.Assertions.assertThrows(
                    IllegalArgumentException.class,
                    () ->
                            engine.loadRuleset(
                                    new ByteArrayInputStream(
                                            """
                                            (defrule bad (item (x ?x))
                                              => (printout t "bad" crlf) (assert (nosuch (z 1))))
                                            """
                                                    .getBytes(StandardCharsets.UTF_8))));
            engine.loadRuleset(
                    new ByteArrayInputStream(
                            """
                            (defrule good (item (x 5)) => (printout t "good" crlf))
                            (fire)
                            """
                                    .getBytes(StandardCharsets.UTF_8)));
            assertEquals("good", out.toString().strip());
        } finally {
            engine.close();
        }
    }

    // ---- 12, 21, 22: one notion of equality for joins, type-node hashing and literals

    @Test
    public void hashedJoinsTypeNodeHashAndNotNilAgreeWithEvaluate() {
        assertEquals(
                // eq tells a symbol (TRUE) from a string, as CLIPS does (5.18)
                "joined 2|nil hit|has price|or 1|2|or 1|2|FALSE TRUE FALSE FALSE",
                run(
                        """
                        (deftemplate a (slot v))
                        (deftemplate b (slot v))
                        (defrule j (a (v ?x)) (b (v ?x)) => (printout t "joined " ?x crlf))
                        (assert (a (v 1)))
                        (assert (b (v 1.0)))
                        (retract 2)
                        (fire)
                        (assert (b (v 2.0)))
                        (assert (a (v 2)))
                        (fire)
                        (deftemplate t (slot x) (slot y))
                        (defrule n0 (t (x nil)) => (printout t "nil hit" crlf))
                        (defrule n1 (t (x a)) => (printout t "a" crlf))
                        (defrule n2 (t (x b)) => (printout t "b" crlf))
                        (defrule n3 (t (x c)) => (printout t "c" crlf))
                        (defrule n4 (t (x d)) => (printout t "d" crlf))
                        (defrule n5 (t (x e)) => (printout t "e" crlf))
                        (assert (t (y 0)))
                        (assert (t (x 1)))
                        (fire)
                        (deftemplate item (slot price))
                        (defrule nn (item (price ~nil)) => (printout t "has price" crlf))
                        (assert (item (price 5)))
                        (fire)
                        (defrule o (t (x 1|2)) => (printout t "or 1|2" crlf))
                        (assert (t (x 2.0)))
                        (fire)
                        (printout t (eq TRUE "true") " " (neq TRUE "TRUE") " "
                          (eq 5 "5") " " (eq "5" 5) crlf)
                        """));
    }

    // ---- 1-5: variables and predicates in patterns

    @Test
    public void aVariableRepeatedInOnePatternComparesTheSlots() {
        assertEquals(
                "same 3|diff 1|own al 4",
                run(
                        """
                        (deftemplate pair (slot a) (slot b))
                        (deftemplate person (slot name))
                        (deftemplate own (slot owner) (slot a) (slot b))
                        (defrule same (pair (a ?x) (b ?x)) => (printout t "same " ?x crlf))
                        (defrule diff (pair (a ?x) (b ~?x)) => (printout t "diff " ?x crlf))
                        (assert (pair (a 1) (b 2)))
                        (assert (pair (a 3) (b 3)))
                        (fire)
                        (defrule o (person (name ?n)) (own (owner ?n) (a ?x) (b ?x))
                          => (printout t "own " ?n " " ?x crlf))
                        (assert (person (name al)))
                        (assert (own (owner bo) (a 1) (b 1)))
                        (assert (own (owner al) (a 1) (b 2)))
                        (assert (own (owner al) (a 4) (b 4)))
                        (fire)
                        """));
    }

    @Test
    public void predicatesWithSwappedOperandsAndLocalVariables() {
        assertEquals(
                "eq3 3|3>y 2|eqswap 1|3>y 1|inverted 9 2|ok 1 5",
                run(
                        """
                        (deftemplate ta (slot x))
                        (deftemplate tb (slot y))
                        (defrule eqswap (ta (x ?x)) (tb (y ?y&:(= ?y ?x)))
                          => (printout t "eqswap " ?y crlf))
                        (defrule eq3 (tb (y ?y&:(= 3 ?y))) => (printout t "eq3 " ?y crlf))
                        (defrule gt (tb (y ?y&:(> 3 ?y))) => (printout t "3>y " ?y crlf))
                        (assert (ta (x 1)))
                        (assert (tb (y 1)))
                        (assert (tb (y 2)))
                        (assert (tb (y 3)))
                        (fire)
                        (deftemplate range (slot lo) (slot hi))
                        (defrule inv (range (lo ?lo) (hi ?hi&:(< ?hi ?lo)))
                          => (printout t "inverted " ?lo " " ?hi crlf))
                        (defrule inv2 (range (hi ?hi&:(> ?hi ?lo)) (lo ?lo))
                          => (printout t "ok " ?lo " " ?hi crlf))
                        (assert (range (lo 1) (hi 5)))
                        (assert (range (lo 9) (hi 2)))
                        (fire)
                        """));
    }

    @Test
    public void anyFunctionTestsASlotAndBoundVariablesKeepTheirEquality() {
        assertEquals(
                "adult 20|even 20|Rule bad was not added.",
                run("""
                (deffunction adult (?a) (>= ?a 18))
                (deftemplate pp (slot age))
                (defrule ad (pp (age ?a&:(adult ?a))) => (printout t "adult " ?a crlf))
                (defrule ev (pp (age ?a&:(evenp ?a))) => (printout t "even " ?a crlf))
                (assert (pp (age 5)))
                (assert (pp (age 20)))
                (fire)
                (defrule bad (pp (age ?a&:(adlt ?a))) => (printout t "bad" crlf))
                """)
                        .replaceAll(" Could not find.*", ""));
        assertEquals(
                "bnd 5",
                run(
                        """
                        (deftemplate ba (slot x))
                        (deftemplate bb (slot y))
                        (defrule bnd (ba (x ?x)) (bb (y ?x&:(> ?x 3)))
                          => (printout t "bnd " ?x crlf))
                        (assert (ba (x 5)))
                        (assert (bb (y 7)))
                        (assert (bb (y 5)))
                        (fire)
                        """));
    }

    // ---- 6-8: rows after exists/not/test, lone negated patterns

    @Test
    public void rowsAfterExistsNotAndTestAreTheTupleRows() {
        assertEquals(
                "x=7|rowtest 0",
                run(
                        """
                        (deftemplate a (slot v) (slot x))
                        (deftemplate b (slot w) (slot x))
                        (deftemplate z (slot v))
                        (defrule ex (exists (b (w 1))) (a (v ?x)) => (printout t "x=" ?x crlf))
                        (assert (b (w 1) (x 99)))
                        (assert (a (v 7) (x 0)))
                        (fire)
                        (defrule rowtest (a (x ?x)) (not (z (v 0))) (b (x =(+ ?x 1)))
                          => (printout t "rowtest " ?x crlf))
                        (assert (b (w 2) (x 1)))
                        (fire)
                        """));
    }

    @Test
    public void aLoneNegatedPatternWatchesItsTemplate() {
        assertEquals(
                "fire1|fire2|no n1|no n1 at all",
                run(
                        """
                        (deftemplate n1 (slot x))
                        (defrule nb (not (n1 (x ?y))) => (printout t "no n1" crlf))
                        (defrule nb2 (not (n1)) => (printout t "no n1 at all" crlf))
                        (reset)
                        (assert (n1 (x 1)))
                        (printout t "fire1" crlf)
                        (fire)
                        (retract 2)
                        (printout t "fire2" crlf)
                        (fire)
                        """));
    }

    // ---- 13: exists, only and multiple

    @Test
    public void quantifierJoinsTrackTheirMatches() {
        assertEquals(
                "fire1|many|exists|fire2|c alone|fire3|fire4|mult1|ex1|fire5|only1 q|fire6",
                run(
                        """
                        (deftemplate goal (slot e))
                        (deftemplate hero (slot n))
                        (defrule alone (goal (e yes)) (only (hero (n ?n)))
                          => (printout t ?n " alone" crlf))
                        (defrule many (goal (e yes)) (multiple (hero (n ?n)))
                          => (printout t "many" crlf))
                        (defrule ex (goal (e yes)) (exists (hero (n ?n)))
                          => (printout t "exists" crlf))
                        (assert (goal (e yes)))
                        (assert (hero (n a)))
                        (retract 3)
                        (assert (hero (n b)))
                        (assert (hero (n c)))
                        (printout t "fire1" crlf)
                        (fire)
                        (retract 4)
                        (printout t "fire2" crlf)
                        (fire)
                        (retract 5)
                        (printout t "fire3" crlf)
                        (fire)
                        (deftemplate h2 (slot n))
                        (defrule only1 (only (h2 (n ?n))) => (printout t "only1 " ?n crlf))
                        (defrule mult1 (multiple (h2 (n ?n))) => (printout t "mult1" crlf))
                        (defrule ex1 (exists (h2 (n ?n))) => (printout t "ex1" crlf))
                        (assert (h2 (n p)))
                        (assert (h2 (n q)))
                        (printout t "fire4" crlf)
                        (fire)
                        (retract 6)
                        (printout t "fire5" crlf)
                        (fire)
                        (retract 7)
                        (printout t "fire6" crlf)
                        (fire)
                        """));
        // a retract the only join never saw (the not join passes it on) is no error
        assertEquals(
                "",
                run(
                        """
                        (deftemplate a (slot id))
                        (deftemplate b (slot id))
                        (deftemplate c (slot x))
                        (defrule onlyc (a (id ?i)) (not (b (id ?i))) (only (c (x ?x)))
                          => (printout t "onlyc " ?i crlf))
                        (assert (a (id 1)))
                        (assert (b (id 1)))
                        (retract 2)
                        (fire)
                        """));
    }

    // ---- 20: one fact may match two patterns

    @Test
    public void aFactMayMatchTwoPatternsOfARule() {
        assertEquals(
                "c-c|b-b|b-a|a-b|a-a",
                run(
                        """
                        (deftemplate g (slot name) (slot hobby))
                        (defrule pairs (g (name ?n1) (hobby ?h)) (g (name ?n2) (hobby ?h))
                          => (printout t ?n1 "-" ?n2 crlf))
                        (assert (g (name a) (hobby chess)))
                        (assert (g (name b) (hobby chess)))
                        (assert (g (name c) (hobby golf)))
                        (fire)
                        (deftemplate a (slot v) (slot w))
                        (defrule r (a (v ?x)) (a (v ?x) (w 1)) => (printout t "r " ?x crlf))
                        (assert (a (v 5) (w 1)))
                        (retract 5)
                        (fire)
                        (defrule nb (a (v ?x) (w 2)) (not (a (v ?x))) => (printout t "never" crlf))
                        (assert (a (v 6) (w 2)))
                        (fire)
                        """));
    }

    // ---- 14: not/and blockers

    @Test
    public void notAndBlockersIgnoreRetractsTheyNeverSaw() {
        assertEquals(
                "fire1|fire2|ok 1",
                run(
                        """
                        (deftemplate order (slot id))
                        (deftemplate hold (slot id) (slot code))
                        (deftemplate release (slot code))
                        (defrule ok (order (id ?o))
                          (not (and (hold (id ?o) (code ?c)) (not (release (code ?c)))))
                          => (printout t "ok " ?o crlf))
                        (assert (order (id 1)))
                        (assert (hold (id 1) (code a)))
                        (assert (release (code b)))
                        (assert (hold (id 1) (code b)))
                        (retract 5)
                        (printout t "fire1" crlf)
                        (fire)
                        (assert (release (code a)))
                        (printout t "fire2" crlf)
                        (fire)
                        """));
    }

    // ---- 25: queries with several patterns

    @Test
    public void multiPatternQueries() {
        assertEquals(
                "7.1 2|7.2 1|7.3 2|7.4 2|7.5 1|7.6 3|lit 1|rev 1",
                run(
                        """
                        (deftemplate g (slot name) (slot hobby))
                        (assert (g (name a) (hobby chess)))
                        (assert (g (name b) (hobby chess)))
                        (assert (g (name c) (hobby golf)))
                        (defquery q71 (declare (variables ?h))
                          (g (name ?n1) (hobby ?h)) (g (name ?n2&~?n1) (hobby ?h)))
                        (printout t "7.1 " (length$ (run-query q71 chess)) crlf)
                        (deftemplate b (slot name))
                        (assert (b (name a)))
                        (defquery q72 (declare (variables ?h))
                          (g (name ?n) (hobby ?h)) (not (b (name ?n))))
                        (printout t "7.2 " (length$ (run-query q72 chess)) crlf)
                        (defquery q73 (declare (variables ?h ?x))
                          (g (name ?n) (hobby ?h)) (g (name ?m&:(neq ?m ?x)) (hobby ?h)))
                        (printout t "7.3 " (length$ (run-query q73 chess a)) crlf)
                        (defquery q74 (declare (variables ?h))
                          (g (name ?n) (hobby ?h&:(neq ?h golf))))
                        (printout t "7.4 " (length$ (run-query q74 chess)) crlf)
                        (deftemplate person (slot name))
                        (deftemplate pet (slot owner))
                        (assert (person (name al)))
                        (assert (pet (owner al)))
                        (assert (pet (owner bo)))
                        (defquery q75 (declare (variables ?z))
                          (person (name ?n)) (pet (owner ?o&:(eq ?o ?n))))
                        (printout t "7.5 " (length$ (run-query q75 1)) crlf)
                        (defquery q76 (declare (variables ?z)) (g (name ?n) (hobby ?h)))
                        (printout t "7.6 " (length$ (run-query q76 1)) crlf)
                        (deftemplate n (slot v) (slot k))
                        (assert (n (v 3) (k a)))
                        (assert (n (v 7) (k a)))
                        (assert (n (v 9) (k b)))
                        (defquery big (declare (variables ?k)) (n (v ?v&:(> ?v 5)) (k ?k)))
                        (printout t "lit " (length$ (run-query big a)) crlf)
                        (defquery small (declare (variables ?k)) (n (v ?v&:(< 5 ?v)) (k ?k)))
                        (printout t "rev " (length$ (run-query small b)) crlf)
                        """));
    }

    // ---- 10: recursive deffunctions

    @Test
    public void recursiveDeffunctionsKeepTheirOwnVariables() {
        assertEquals(
                "55",
                run(
                        """
                        (deffunction fib (?n)
                          (if (< ?n 2) then ?n
                           else (bind ?a (fib (- ?n 1))) (bind ?b (fib (- ?n 2))) (+ ?a ?b)))
                        (printout t (fib 10) crlf)
                        """));
        assertEquals(
                "30",
                run(
                        """
                        (deffunction g (?n)
                          (bind ?t (* ?n 10)) (if (> ?n 0) then (g (- ?n 1))) ?t)
                        (printout t (g 3) crlf)
                        """));
    }

    /** Like run, but a runtime error is printed as "[ERROR] message" and the next form runs. */
    static String runLenient(String clips) {
        Rete engine = new Rete();
        try {
            StringWriter out = new StringWriter();
            engine.addPrintWriter("test", out);
            org.morendo.rete.functions.io.BatchFunction batch =
                    (org.morendo.rete.functions.io.BatchFunction)
                            engine.findFunction(org.morendo.rete.functions.io.BatchFunction.BATCH);
            batch.parse(
                    engine,
                    new ByteArrayInputStream(clips.getBytes(StandardCharsets.UTF_8)),
                    null,
                    true);
            return out.toString().strip().replace(System.lineSeparator(), "|");
        } finally {
            engine.close();
        }
    }

    // ---- 4.4, 4.5, 4.6, 4.9: constructs, reset

    @Test
    public void undeftemplateRemovesAnUnusedTemplateOnly() {
        assertEquals(
                "Cannot undefine deftemplate u while it is in use.|f-2 (u (y 1) )|for a total of 1",
                runLenient(
                        """
                        (deftemplate u (slot x))
                        (undeftemplate u)
                        (deftemplate u (slot y))
                        (assert (u (y 1)))
                        (undeftemplate u)
                        (facts u)
                        """));
    }

    @Test
    public void resetRestoresDefglobalsAndResetFactsKeepsTheAgendaWhole() {
        assertEquals(
                "g 5|rb",
                run(
                        """
                        (defglobal ?*g* = 5)
                        (bind ?*g* 6)
                        (reset)
                        (printout t "g " ?*g* crlf)
                        (deftemplate a (slot x))
                        (deftemplate b (slot x))
                        (defrule rb (b (x ?x)) (not (a (x ?x))) => (printout t "rb" crlf))
                        (assert (a (x 1)))
                        (assert (b (x 1)))
                        (reset-facts)
                        (retract 2)
                        (fire)
                        """));
    }

    @Test
    public void assertWithDefaultsAndUnknownSlots() {
        assertEquals(
                "3|[ERROR] template p has no slot named zz",
                runLenient(
                        """
                        (deftemplate p (slot y (default 3)))
                        (bind ?f (assert (p)))
                        (printout t (fact-slot-value ?f y) crlf)
                        (assert (p (zz 1)))
                        """));
    }

    // ---- 4.8: effective-date alone, 4.10: the agenda keeps its strategy order

    @Test
    public void effectiveDateAloneDelaysTheRule() {
        assertEquals(
                "now",
                run(
                        """
                        (deftemplate a (slot x))
                        (defrule later (declare (effective-date "01/01/2099 00:00")) (a)
                          => (printout t "later" crlf))
                        (defrule now (a) => (printout t "now" crlf))
                        (assert (a (x 1)))
                        (fire)
                        """));
    }

    @Test
    public void manyActivationsFireNewestFirst() {
        assertEquals(
                "s 5|s 4|s 3|s 2|s 1",
                run(
                        """
                        (deftemplate s (slot n))
                        (defrule r (s (n ?n)) => (printout t "s " ?n crlf))
                        (assert (s (n 1)))
                        (assert (s (n 2)))
                        (assert (s (n 3)))
                        (assert (s (n 4)))
                        (assert (s (n 5)))
                        (fire)
                        """));
    }

    // ---- 5.7 - 5.18: built-in functions

    @Test
    public void mathFunctionsFollowClips() {
        assertEquals(
                "3|-3|3.0|3000000000|-2|-1|TRUE|TRUE|3.5|2.0|1024.0|ab-|3|2|(a)|FALSE|TRUE",
                run(
                        """
                        (printout t (round 2.7) crlf)
                        (printout t (round -2.5) crlf)
                        (printout t (rint 2.7) crlf)
                        (printout t (floor 3000000000.5) crlf)
                        (printout t (ceil -2.5) crlf)
                        (printout t (mod -7 3) crlf)
                        (printout t (oddp -3) crlf)
                        (printout t (evenp 4) crlf)
                        (printout t (/ 7 2) crlf)
                        (printout t (/ 4 2) crlf)
                        (printout t (** 2 10) crlf)
                        (printout t (str-replace "aXbX" "X" "") (str-replace "X" "X" "-") crlf)
                        (printout t (bit-or 1 (+ 1 1)) crlf)
                        (printout t (bit-and 6 (+ 1 2)) crlf)
                        (printout t (delete$ (create$ a b c) 2 (+ 1 2)) crlf)
                        (printout t (neq a b a) crlf)
                        (printout t (eq a a a) crlf)
                        """));
    }

    @Test
    public void arithmeticErrorsAreReported() {
        assertEquals(
                "[ERROR] /: division by zero|[ERROR] sqrt: the result is not a finite number"
                        + " (NaN)|next",
                runLenient(
                        """
                        (printout t (/ 1 0) crlf)
                        (printout t (sqrt -1) crlf)
                        (printout t next crlf)
                        """));
    }

    @Test
    public void listFunctionsHandleIndexesAndPositions() {
        assertEquals(
                "2|FALSE|(b c)|3",
                runLenient(
                        """
                        (printout t (member$ b (create$ a b)) crlf)
                        (printout t (member$ z (create$ a b)) crlf)
                        (printout t (rest$ (create$ a b c)) crlf)
                        (printout t (length$ "abc") crlf)
                        """));
    }

    @Test
    public void factAddressesCompareWithEqAndNeq() {
        assertEquals(
                "pair 1 2",
                run(
                        """
                        (deftemplate p (slot n))
                        (defrule r ?a <- (p (n ?x)) ?b <- (p (n ?y&:(> ?y ?x)))
                          (test (neq ?a ?b)) => (printout t "pair " ?x " " ?y crlf))
                        (assert (p (n 1)))
                        (assert (p (n 2)))
                        (fire)
                        """));
    }

    // ---- 6.1, 6.2, 6.5: definstance

    @Test
    public void definstanceIsDynamicAndAssertsOnce() {
        assertEquals(
                "woolfel.examples.model.Account|2|f-2 (woolfel.examples.model.Account"
                        + " (accountId nil) (accountType nil) (age 0) (areaCode nil)"
                        + " (exchange nil) (ext nil) (first \"Bob\") (last nil)"
                        + " (middle nil) (number nil) (officeCode nil)"
                        + " (regionCode nil) (status nil) (title nil)"
                        + " (username nil) )|for a total of 1|1|2",
                run(
                        """
                        (defclass woolfel.examples.model.Account)
                        (bind ?a (new woolfel.examples.model.Account))
                        (set-member ?a first "Ann")
                        (definstance ?a woolfel.examples.model.Account)
                        (definstance ?a woolfel.examples.model.Account)
                        (printout t (fact-count) crlf)
                        (set-member ?a first "Bob")
                        (facts woolfel.examples.model.Account)
                        (retract 2)
                        (printout t (fact-count) crlf)
                        (definstance ?a woolfel.examples.model.Account)
                        (printout t (fact-count) crlf)
                        """));
    }

    // ---- 7.7, 7.8, 7.9: queries

    @Test
    public void queryResultsAreCopiesAndNegatedQueriesWork() {
        assertEquals(
                "1 1|2|[ERROR] run-query: no query named nosuch",
                runLenient(
                        """
                        (deftemplate n (slot k) (slot v))
                        (deftemplate m (slot k))
                        (assert (n (k 1) (v 5)))
                        (assert (n (k 2) (v 7)))
                        (assert (m (k 3)))
                        (defquery qp (declare (variables ?x)) (n (k ?x) (v ?v)))
                        (bind ?r1 (run-query qp 1))
                        (bind ?r2 (run-query qp 2))
                        (printout t (length$ ?r1) " " (length$ ?r2) crlf)
                        (defquery qn (declare (variables ?x)) (n (k ?k)) (not (m (k ?j&:(< ?j ?k)))))
                        (printout t (length$ (run-query qn 0)) crlf)
                        (run-query nosuch 1)
                        """));
    }

    // ---- 8.3: batch goes on after an error; 8.5: close twice

    @Test
    public void batchContinuesAfterAnErrorAndCloseIsIdempotent() {
        assertEquals(
                "one|[ERROR] /: division by zero|two",
                runLenient(
                        """
                        (printout t one crlf)
                        (/ 1 0)
                        (printout t two crlf)
                        """));
        Rete engine = new Rete();
        engine.close();
        engine.close();
        org.junit.jupiter.api.Assertions.assertTrue(engine.isClosed());
    }

    // ---- 3.18: depth fires the most recent activation first, as CLIPS does

    @Test
    public void depthFiresTheNewestActivationFirst() {
        // the expected orders are what CLIPS 6.4 prints for the same rules
        assertEquals(
                "r1|r2|single|pair",
                run(
                        """
                        (deftemplate a (slot x))
                        (deftemplate b (slot x))
                        (defrule pair (a (x ?x)) (b (x ?x)) => (printout t "pair" crlf))
                        (defrule single (a (x 9)) => (printout t "single" crlf))
                        (defrule r1 (b (x 5)) => (printout t "r1" crlf))
                        (defrule r2 (b (x 5)) => (printout t "r2" crlf))
                        (assert (a (x 1)))
                        (assert (b (x 1)))
                        (assert (a (x 9)))
                        (assert (b (x 5)))
                        (fire)
                        """));
        assertEquals(
                "q|p 1|m|p 1|q",
                run(
                        """
                        (deftemplate b (slot x))
                        (deftemplate a (slot x) (slot y))
                        (defrule p (a (x ?x)) (b (x ?x)) => (printout t "p " ?x crlf))
                        (defrule q (a (y 1)) => (printout t "q" crlf))
                        (defrule m ?f <- (a (x 1) (y 0)) => (modify ?f (y 1)) (printout t "m" crlf))
                        (assert (b (x 1)))
                        (assert (a (x 1) (y 0)))
                        (assert (a (x 2) (y 1)))
                        (fire)
                        """));
        assertEquals(
                "M a2 c2|M a2 c1|M a1 c2|M a1 c1",
                run(
                        """
                        (deftemplate a (slot n))
                        (deftemplate b (slot x))
                        (deftemplate c (slot n))
                        (defrule M (b (x 2)) (a (n ?n)) (c (n ?m))
                          => (printout t "M a" ?n " c" ?m crlf))
                        (assert (a (n 1)))
                        (assert (a (n 2)))
                        (assert (c (n 1)))
                        (assert (c (n 2)))
                        (assert (b (x 2)))
                        (fire)
                        """));
        assertEquals(
                "variable matched cy|literal matched",
                run(
                        """
                        (deftemplate person (slot name))
                        (assert (person (name "cy")))
                        (defrule lit (person (name "cy")) => (printout t "literal matched" crlf))
                        (defrule var (person (name ?n)) => (printout t "variable matched " ?n crlf))
                        (fire)
                        """));
    }

    @Test
    public void breadthIsTheReverseOrder() {
        assertEquals(
                "r2|r1|s",
                run(
                        """
                        (set-strategy breadth)
                        (deftemplate a (slot n))
                        (deftemplate b (slot x))
                        (defrule r1 (b (x 1)) => (printout t "r1" crlf))
                        (defrule r2 (b (x 1)) => (printout t "r2" crlf))
                        (defrule s (a (n 9)) => (printout t "s" crlf))
                        (assert (b (x 1)))
                        (assert (a (n 9)))
                        (fire)
                        """));
    }

    // ---- 10.6: a not/and whose blocker goes with the retracted fact does not fire again

    @Test
    public void aNestedNotAndRuleFiresOnce() {
        assertEquals(
                "quiet|retract hold|done",
                run(
                        """
                        (deftemplate customer (slot name) (slot region))
                        (deftemplate embargo (slot region))
                        (deftemplate hold (slot customer))
                        (defrule quiet
                          (not (and (hold (customer ?c))
                                    (not (and (customer (name ?c) (region ?r))
                                              (embargo (region ?r))))))
                        =>
                          (printout t "quiet" crlf))
                        (assert (customer (name "acme") (region "north")))
                        (assert (embargo (region "north")))
                        (bind ?h (assert (hold (customer "acme"))))
                        (fire)
                        (printout t "retract hold" crlf)
                        (retract ?h)
                        (fire)
                        (printout t "done" crlf)
                        """));
    }

    // ---- 2.14: multifield patterns; the expected output is what CLIPS 6.4 prints

    @Test
    public void aSequenceMatchesEverySegmentation() {
        assertEquals(
                "0 2|2 0",
                run(
                        """
                        (deftemplate m (multislot items) (slot k))
                        (defrule split (m (items $?a b $?c))
                          => (printout t (length$ ?a) " " (length$ ?c) crlf))
                        (assert (m (items b x b)))
                        (fire)
                        """));
    }

    @Test
    public void aFieldInAMultislotMatchesOneField() {
        assertEquals(
                "exact 1|one 2|onev 2 a|onev 3 b|nota 3|orab 4",
                run(
                        """
                        (deftemplate m (multislot items) (slot k))
                        (defrule exact (m (k ?k) (items a b c)) => (printout t "exact " ?k crlf))
                        (defrule one (m (k ?k) (items a)) => (printout t "one " ?k crlf))
                        (defrule onev (m (k ?k) (items ?x)) => (printout t "onev " ?k " " ?x crlf))
                        (defrule nota (m (k ?k) (items ~a)) => (printout t "nota " ?k crlf))
                        (defrule orab (m (k ?k) (items a|b ?)) => (printout t "orab " ?k crlf))
                        (assert (m (k 1) (items a b c)))
                        (fire)
                        (assert (m (k 2) (items a)))
                        (fire)
                        (assert (m (k 3) (items b)))
                        (fire)
                        (assert (m (k 4) (items b c)))
                        (fire)
                        """));
    }

    @Test
    public void fieldsBindJoinAndTest() {
        assertEquals(
                "ends 1 1|big 1 5|member 1 5|none 7",
                run(
                        """
                        (deftemplate m (multislot items) (slot k))
                        (deftemplate v (slot x))
                        (defrule ends (m (k ?k) (items ?x $? ?x))
                          => (printout t "ends " ?k " " ?x crlf))
                        (defrule member (v (x ?x)) (m (k ?k) (items $? ?x $?))
                          => (printout t "member " ?k " " ?x crlf))
                        (defrule none (v (x ?x)) (not (m (items $? ?x $?)))
                          => (printout t "none " ?x crlf))
                        (defrule big (m (k ?k) (items $? ?x&:(> ?x 2) $?))
                          => (printout t "big " ?k " " ?x crlf))
                        (assert (m (k 1) (items 1 5 1)))
                        (fire)
                        (assert (v (x 5)))
                        (fire)
                        (assert (v (x 7)))
                        (fire)
                        """));
    }

    @Test
    public void wildcardsMatchAnyField() {
        assertEquals(
                "three 1|three 1",
                run(
                        """
                        (deftemplate m (multislot items) (slot k))
                        (defrule three (m (k ?k) (items $? $?)) => (printout t "three " ?k crlf))
                        (assert (m (k 1) (items a)))
                        (fire)
                        """));
        assertEquals(
                "two 2",
                run(
                        """
                        (deftemplate m (multislot items) (slot k) (slot j))
                        (defrule two (m (j ?) (k ?k) (items ? ?)) => (printout t "two " ?k crlf))
                        (assert (m (k 2) (items c d)))
                        (assert (m (k 3) (items c)))
                        (assert (m (k 4) (items c d e)))
                        (fire)
                        """));
    }

    @Test
    public void aFactAddressInASequenceIsTheFact() {
        assertEquals(
                "gone|empty 2|prefix 3|last 3 3|last 3 8",
                run(
                        """
                        (deftemplate m (multislot items) (slot k))
                        (deftemplate p (multislot l))
                        (deftemplate go (slot x))
                        (defrule gone ?f <- (m (items $? b $?))
                          => (retract ?f) (printout t "gone" crlf))
                        (defrule empty (m (k ?k) (items)) => (printout t "empty " ?k crlf))
                        (defrule prefix (p (l $?x)) (m (k ?k) (items $?x $?))
                          => (printout t "prefix " ?k crlf))
                        (defrule last (m (k ?k) (items $? ?y))
                          => (printout t "last " ?k " " ?y crlf))
                        (defrule change ?g <- (go (x ?n)) ?f <- (m (k 3) (items $?all))
                          => (retract ?g) (modify ?f (items ?n 8)))
                        (assert (m (k 1) (items b x b)))
                        (fire)
                        (assert (m (k 2)))
                        (fire)
                        (assert (p (l 1 2)))
                        (assert (m (k 3) (items 1 2 3)))
                        (fire)
                        (assert (go (x 9)))
                        (fire)
                        """));
    }

    @Test
    public void modifySplicesMultifieldVariables() {
        assertEquals(
                "rm 1 a=1 c=1|rm 1 a=1 c=0|1 a|4 x c e y",
                run(
                        """
                        (deftemplate m (multislot items) (slot k))
                        (deftemplate n (multislot items))
                        (defrule rm ?f <- (m (k ?k) (items $?a b $?c))
                          => (printout t "rm " ?k " a=" (length$ ?a) " c=" (length$ ?c) crlf)
                             (modify ?f (items $?a $?c)))
                        (defrule copy (m (k 2) (items $?a d $?c))
                          => (assert (n (items x $?a $?c y))))
                        (assert (m (k 1) (items a b b)))
                        (fire)
                        (printout t (length$ (fact-slot-value 2 items)) " "
                          (implode$ (fact-slot-value 2 items)) crlf)
                        (assert (m (k 2) (items c d e)))
                        (fire)
                        (printout t (length$ (fact-slot-value 4 items)) " "
                          (implode$ (fact-slot-value 4 items)) crlf)
                        """));
    }

    @Test
    public void anUnsetMultislotIsEmpty() {
        assertEquals(
                "0|f-1 (_initialFact)|f-2 (m (items) (k 1) )|for a total of 2",
                run(
                        """
                        (deftemplate m (multislot items) (slot k))
                        (assert (m (k 1)))
                        (printout t (length$ (fact-slot-value 2 items)) crlf)
                        (facts)
                        """));
    }

    @Test
    public void equalListsJoin() {
        assertEquals(
                "same",
                run(
                        """
                        (deftemplate p (multislot l))
                        (deftemplate q (multislot l))
                        (defrule same (p (l $?x)) (q (l $?x)) => (printout t "same" crlf))
                        (assert (p (l 1 2)))
                        (assert (q (l 1 2)))
                        (assert (q (l 2 1)))
                        (fire)
                        """));
    }

    @Test
    public void multifieldPatternsAreCheckedAndPrinted() {
        String out =
                runLenient(
                        """
                        (deftemplate m (multislot items) (slot k))
                        (deftemplate p (slot a))
                        (defrule split (m (items $?a b $?c)) => (printout t "x"))
                        (ppdefrule split)
                        (defrule bad (p (a x y)) => (printout t "x"))
                        (defquery q (declare (variables ?k)) (m (k ?k) (items a)))
                        """);
        assertTrue(out.contains("(items $?a b $?c)"), out);
        assertTrue(out.contains("slot a of p holds one value"), out);
        assertTrue(out.contains("a query pattern takes multislot items only whole"), out);
    }

    // ---- 10.9: a predicate node is shared only by patterns reading the same columns

    @Test
    public void predicateNodesShareOnlyTheSameColumns() {
        assertEquals(
                "r1",
                run(
                        """
                        (deftemplate p (slot a) (slot b) (slot c))
                        (defrule r1 (p (a ?y) (b ?x&:(> ?x ?y))) => (printout t "r1" crlf))
                        (defrule r2 (p (c ?y) (b ?x&:(> ?x ?y))) => (printout t "r2" crlf))
                        (assert (p (a 1) (b 5) (c 9)))
                        (fire)
                        """));
    }

    // ---- 7.14: exists, only and multiple in a defquery

    @Test
    public void queriesTakeExistsOnlyAndMultiple() {
        assertEquals(
                "exists 2|only 1 3 8|multiple 1 2|pred 2|other 3|first 3 6|any 1 0|one 1 0"
                        + "|then 3|again 2|after 1 0|not 1 3|[ERROR] defgraphquery gq: exists,"
                        + " only and multiple are not supported in graph queries|graph refused",
                runLenient(
                        """
                        (deftemplate customer (slot name) (slot region))
                        (deftemplate order (slot customer) (slot item))
                        (assert (customer (name ann) (region east)))
                        (assert (customer (name bob) (region east)))
                        (assert (customer (name cy) (region east)))
                        (assert (customer (name dan) (region west)))
                        (assert (order (customer ann) (item x)))
                        (assert (order (customer ann) (item y)))
                        (assert (order (customer bob) (item z)))
                        (defquery q-exists (declare (variables ?r))
                          (customer (name ?n) (region ?r)) (exists (order (customer ?n))))
                        (defquery q-only (declare (variables ?r))
                          (customer (name ?n) (region ?r)) (only (order (customer ?n))))
                        (defquery q-multiple (declare (variables ?r))
                          (customer (name ?n) (region ?r)) (multiple (order (customer ?n))))
                        (defquery q-pred (declare (variables ?r))
                          (customer (name ?n) (region ?r))
                          (exists (order (customer ?c&:(eq ?c ?n)))))
                        (defquery q-other (declare (variables ?r))
                          (customer (name ?n) (region ?r)) (exists (order (customer ~?n))))
                        (defquery q-first (declare (variables ?r))
                          (exists (order (customer ann))) (customer (region ?r)))
                        (defquery q-any (declare (variables ?c)) (exists (order (customer ?c))))
                        (defquery q-one (declare (variables ?c)) (only (order (customer ?c))))
                        (defquery q-then (declare (variables ?r))
                          (customer (name ?n) (region ?r)) (exists (order (customer ?n)))
                          (order (customer ?n) (item ?i)))
                        (defquery q-not (declare (variables ?r))
                          (customer (name ?n) (region ?r)) (exists (order (customer ?n)))
                          (not (order (customer ?n) (item y))))
                        (printout t "exists " (length$ (run-query q-exists east)) crlf)
                        (bind ?o (run-query q-only east))
                        (printout t "only " (length$ ?o) " "
                          (fact-index (nth$ 1 (nth$ 1 ?o))) " "
                          (fact-index (nth$ 2 (nth$ 1 ?o))) crlf)
                        (bind ?m (run-query q-multiple east))
                        (printout t "multiple " (length$ ?m) " "
                          (fact-index (nth$ 1 (nth$ 1 ?m))) crlf)
                        (printout t "pred " (length$ (run-query q-pred east)) crlf)
                        (printout t "other " (length$ (run-query q-other east)) crlf)
                        (bind ?f (run-query q-first east))
                        (printout t "first " (length$ ?f) " "
                          (fact-index (nth$ 1 (nth$ 1 ?f))) crlf)
                        (printout t "any " (length$ (run-query q-any ann)) " "
                          (length$ (run-query q-any dan)) crlf)
                        (printout t "one " (length$ (run-query q-one bob)) " "
                          (length$ (run-query q-one ann)) crlf)
                        (printout t "then " (length$ (run-query q-then east)) crlf)
                        (printout t "again " (length$ (run-query q-exists east)) crlf)
                        (retract 8)
                        (printout t "after " (length$ (run-query q-exists east)) " "
                          (length$ (run-query q-only east)) crlf)
                        (assert (order (customer bob) (item z)))
                        (bind ?n (run-query q-not east))
                        (printout t "not " (length$ ?n) " "
                          (fact-index (nth$ 1 (nth$ 1 ?n))) crlf)
                        (defgraphquery gq (declare (variables ?x)) (exists (Node (id ?x))))
                        (printout t "graph refused" crlf)
                        """));
    }

    // ---- 10.17: (type NUMBER) is accepted, as an untyped slot

    @Test
    public void numberIsAnUntypedSlot() {
        assertEquals(
                "3 2.5",
                run(
                        """
                        (deftemplate n (slot x (type NUMBER)) (slot y (type NUMBER)))
                        (assert (n (x 3) (y 2.5)))
                        (printout t (fact-slot-value 2 x) " " (fact-slot-value 2 y) crlf)
                        """));
    }

    // ---- 10.7: a typed slot without a default starts as in CLIPS (CLIPS 6.4 prints the same)

    @Test
    public void typedSlotsHaveCLIPSDefaults() {
        assertEquals(
                "0 0.0 [] nil 0 5 0|1 0.0 0|yes",
                run(
                        """
                        (deftemplate t (slot i (type INTEGER)) (slot f (type FLOAT))
                          (slot s (type STRING)) (slot u) (slot n (type NUMBER))
                          (slot d (type INTEGER) (default 5)) (multislot m))
                        (assert (t))
                        (printout t (fact-slot-value 2 i) " " (fact-slot-value 2 f) " ["
                          (fact-slot-value 2 s) "] " (fact-slot-value 2 u) " "
                          (fact-slot-value 2 n) " " (fact-slot-value 2 d) " "
                          (length$ (fact-slot-value 2 m)) crlf)
                        (printout t (+ (fact-slot-value 2 i) 1) " " (fact-slot-value 2 f) " "
                          (str-length (fact-slot-value 2 s)) crlf)
                        (defrule r (t (i ?i&:(< ?i 1))) => (printout t "yes" crlf))
                        (fire)
                        """));
    }

    // ---- 10.13: a modify that changes nothing does not re-activate (CLIPS 6.4 prints the same)

    @Test
    public void aModifyThatChangesNothingChangesNothing() {
        assertEquals(
                "change 1|change 1|same 3|3|other|1|2",
                run(
                        """
                        (deftemplate m (slot k) (multislot items))
                        (deftemplate go (slot x))
                        (defrule change (go (x ?n)) ?f <- (m (k 3))
                          => (printout t "change " ?n crlf) (modify ?f (items ?n 8)))
                        (defrule same (m (k ?k)) => (printout t "same " ?k crlf))
                        (assert (m (k 3)))
                        (assert (go (x 1)))
                        (printout t (fire 10) crlf)
                        (defrule other ?f <- (m (k 3))
                          => (printout t "other" crlf) (modify ?f (k 3)))
                        (printout t (fire 10) crlf)
                        (printout t (length$ (fact-slot-value 2 items)) crlf)
                        """));
    }

    // ---- 10.14: the shell's channel hands output on as it comes, and the engine waits for it

    @Test
    public void aStreamingChannelBoundsTheWaitingOutput() {
        Rete engine = new Rete();
        try {
            java.util.concurrent.atomic.AtomicInteger produced =
                    new java.util.concurrent.atomic.AtomicInteger();
            // a console writer sees each message as the engine writes it
            engine.addPrintWriter(
                    "count",
                    new java.io.Writer() {
                        @Override
                        public void write(char[] buf, int off, int len) {
                            if (len == 1 && buf[off] == 'n') {
                                produced.incrementAndGet();
                            }
                        }

                        @Override
                        public void flush() {}

                        @Override
                        public void close() {}
                    });
            org.morendo.messagerouter.StringChannel channel =
                    engine.getMessageRouter().openChannel("stream");
            int[] consumed = {0};
            int[] maxLead = {0};
            Object[] last = {null};
            channel.executeCommand(
                    "(loop-for-count (?i 1 50000) (printout t n crlf))",
                    event -> {
                        last[0] = event.getType();
                        if ("n".equals(event.getMessage())) {
                            consumed[0]++;
                            if (consumed[0] == 1) {
                                // a slow terminal: the engine must wait, not run ahead
                                try {
                                    Thread.sleep(300);
                                } catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                }
                            }
                            maxLead[0] = Math.max(maxLead[0], produced.get() - consumed[0]);
                        }
                    });
            assertEquals(50000, consumed[0]);
            assertEquals(org.morendo.messagerouter.MessageEvent.Type.RESULT, last[0]);
            assertTrue(
                    maxLead[0] <= org.morendo.messagerouter.MessageRouter.STREAM_LIMIT,
                    "the engine ran " + maxLead[0] + " lines ahead");
        } finally {
            engine.close();
        }
    }

    // ---- 5.18: symbols and strings are distinct types (CLIPS 6.4 prints the same)

    @Test
    public void symbolsAndStringsAreDistinct() {
        assertEquals(
                "a \"b c\" 3 4.5 nil \"q\\\"t\"|4|TRUE TRUE TRUE"
                        + "|FALSE TRUE TRUE TRUE FALSE TRUE TRUE|TRUE TRUE TRUE ABC TRUE TRUE"
                        + "|x \"y z\" 1|TRUE TRUE TRUE TRUE|crlf|"
                        + "f-1 (_initialFact)|f-2 (p (x red) (s \"red\") (m a \"b c\" 3) (u nil) )"
                        + "|for a total of 2|both|both",
                run(
                        """
                        (printout t (implode$ (create$ a "b c" 3 4.5 nil "q\\"t")) crlf)
                        (printout t (length$ (explode$ "a \\"b c\\" 3 nil")) crlf)
                        (printout t (stringp (nth$ 2 (explode$ "a \\"b c\\" 3"))) " "
                          (symbolp (nth$ 1 (explode$ "a \\"b c\\" 3"))) " "
                          (integerp (nth$ 3 (explode$ "a \\"b c\\" 3"))) crlf)
                        (printout t (eq red "red") " " (eq red red) " " (neq red "red") " "
                          (symbolp red) " " (stringp red) " " (stringp "red") " "
                          (lexemep red) crlf)
                        (printout t (symbolp (sym-cat a b)) " " (eq (sym-cat a b) ab) " "
                          (stringp (str-cat a b)) " " (upcase abc) " " (symbolp (upcase abc))
                          " " (stringp (upcase "abc")) crlf)
                        (printout t (implode$ (explode$ "x \\"y z\\" 1")) crlf)
                        (printout t (symbolp nil) " " (symbolp TRUE) " "
                          (stringp (string-to-field "\\"s\\"")) " "
                          (symbolp (string-to-field "w")) crlf)
                        (bind ?c crlf)
                        (printout t "crlf" ?c)
                        (deftemplate p (slot x) (slot s) (multislot m) (slot u))
                        (assert (p (x red) (s "red") (m a "b c" 3)))
                        (facts)
                        (defrule both (p (x "red") (s red)) => (printout t "both "))
                        (defrule both2 (p (x red) (s "red")) => (printout t "both" crlf))
                        (fire)
                        """));
    }

    // ---- 10.18: the shell's line reader keeps the backslash of an escaped quote

    @Test
    public void theShellReadsAnEscapedQuote() throws Exception {
        String line = "(printout t \"a\\\"b\" \"c\\\\d\" \"!!\" crlf)";
        try (org.jline.terminal.Terminal terminal =
                new org.jline.terminal.impl.DumbTerminal(
                        new ByteArrayInputStream((line + "\n").getBytes(StandardCharsets.UTF_8)),
                        new java.io.ByteArrayOutputStream())) {
            assertEquals(line, org.morendo.shell.Shell.lineReader(terminal).readLine(""));
        }
        assertEquals("a\"bc\\d!!", run(line));
    }
}
