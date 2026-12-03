package woolfel.rete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.morendo.rete.Rete;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;

/** Regression tests for the defects listed in the second bug analysis (Bugs-02). */
public class Bugs02Test {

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

    // ---- 2.1: removing a rule keeps other rules' forall and (not (and ...)) sub-networks

    @Test
    public void undefruleKeepsAnotherRulesNotAnd() {
        assertEquals(
                "x|na 2",
                run(
                        """
                        (deftemplate a (slot v))
                        (deftemplate b (slot v))
                        (deftemplate c (slot v))
                        (defrule o1 (b (v ?x)) => (printout t "o1 " ?x crlf))
                        (defrule na (a (v ?x)) (not (and (b (v ?x)) (c (v ?x))))
                          => (printout t "na " ?x crlf))
                        (undefrule o1)
                        (assert (a (v 2)))
                        (assert (b (v 2)))
                        (assert (c (v 2)))
                        (fire)
                        (printout t x crlf)
                        (retract 3)
                        (fire)
                        """));
    }

    @Test
    public void redefiningARuleKeepsAnotherRulesForall() {
        assertEquals(
                "fa 2",
                run(
                        """
                        (deftemplate a (slot v))
                        (deftemplate b (slot v))
                        (deftemplate c (slot v))
                        (defrule o1 (b (v ?x)) => (printout t "o1 " ?x crlf))
                        (defrule fa (a (v ?x)) (forall (b (v ?x)) (c (v ?x)))
                          => (printout t "fa " ?x crlf))
                        (defrule o1 (b (v ?x)) => (printout t "o1b " ?x crlf))
                        (assert (a (v 2)))
                        (assert (b (v 2)))
                        (assert (c (v 2)))
                        (assert (b (v 3)))
                        (assert (a (v 3)))
                        (undefrule o1)
                        (fire)
                        """));
    }

    // ---- 7.1: inputs that ended the shell

    @Test
    public void aParserFailureOrANullResultIsAnErrorEvent() {
        Rete engine = new Rete();
        try {
            org.morendo.messagerouter.StringChannel channel =
                    engine.getMessageRouter().openChannel("bugs02");
            java.util.List<org.morendo.messagerouter.MessageEvent> events =
                    new java.util.ArrayList<>();
            channel.executeCommand(
                    "(defrule e2 (exists (test (> 2 1))) => (printout t hi crlf))", events::add);
            channel.executeCommand("(get-member)", events::add);
            channel.executeCommand("(+ 1 2)", events::add);
            java.util.List<String> kinds = new java.util.ArrayList<>();
            for (org.morendo.messagerouter.MessageEvent event : events) {
                if (event.getType() != org.morendo.messagerouter.MessageEvent.Type.COMMAND) {
                    kinds.add(event.getType().toString());
                }
            }
            assertEquals(3, kinds.size(), kinds.toString());
            assertEquals("RESULT", kinds.get(2));
            org.morendo.rete.DefaultReturnVector rv = new org.morendo.rete.DefaultReturnVector();
            rv.addReturnValue(null);
            assertEquals("nil\n", rv.toString());
        } finally {
            engine.close();
        }
    }

    // ---- 3.1: a slot variable holding a fact id names that fact, not its own pattern's

    @Test
    public void slotVariableHoldingAnIdNamesThatFact() {
        assertEquals(
                "node|f-3 (link (target 2) )|for a total of 2",
                run("""
                (deftemplate node (slot name))
                (deftemplate link (slot target))
                (assert (node (name a)))
                (assert (link (target 2)))
                (defrule r (link (target ?t))
                  => (printout t (fact-relation ?t) crlf) (retract ?t))
                (fire)
                (facts)
                """)
                        .replace("f-1 (_initialFact)|", ""));
        assertEquals(
                "f-2 (node (name a) )|f-3 (link (target 2) )|f-4 (node (name b) )|for a total of 4",
                run("""
                (deftemplate node (slot name))
                (deftemplate link (slot target))
                (assert (node (name z)))
                (assert (link (target 2)))
                (defrule r (link (target ?t)) => (modify ?t (name a)) (duplicate ?t (name b)))
                (fire)
                (facts)
                """)
                        .replace("f-1 (_initialFact)|", ""));
    }

    // ---- 1.5: a variable used twice in a negated pattern that is not the first condition

    @Test
    public void repeatedVariableInANotPatternCompiles() {
        String rules =
                """
                (deftemplate go (slot n))
                (deftemplate pair (slot a) (slot b))
                (defrule r (go) (not (pair (a ?x) (b ?x))) => (printout t "no equal pair" crlf))
                (defrule s (go) (not (pair (a ?a) (b ?b&~?a))) => (printout t "no unequal pair" crlf))
                (defrule t (go) (not (and (pair (a ?a) (b ?b&~?a)) (go)))
                  => (printout t "no unequal pair and go" crlf))
                """;
        assertEquals(
                "no equal pair", run(rules + "(assert (pair (a 1) (b 2))) (assert (go)) (fire)"));
        assertEquals(
                "no unequal pair|no unequal pair and go",
                run(rules + "(assert (pair (a 3) (b 3))) (assert (go)) (fire)"));
    }

    // ---- 1.1: variables first bound inside exists, multiple or not stay there

    @Test
    public void variablesInsideExistsMultipleAndNotStayInside() {
        assertEquals(
                "v=right",
                run(
                        """
                        (deftemplate go (slot n))
                        (deftemplate a (slot x))
                        (deftemplate b (slot w) (slot y))
                        (defrule r (go) (exists (a (x ?v))) (b (w ?w) (y ?v))
                          => (printout t "v=" ?v crlf))
                        (assert (go))
                        (assert (a (x 1)))
                        (assert (b (w wrong) (y right)))
                        (fire)
                        """));
        assertEquals(
                "r 2",
                run(
                        """
                        (deftemplate a (slot x))
                        (deftemplate b (slot y))
                        (defrule r (exists (a (x ?v))) (b (y ?v)) => (printout t "r " ?v crlf))
                        (assert (a (x 1)))
                        (assert (a (x 2)))
                        (assert (b (y 2)))
                        (fire)
                        """));
        assertEquals(
                "m 7",
                run(
                        """
                        (deftemplate go (slot n))
                        (deftemplate a (slot x))
                        (deftemplate b (slot y))
                        (defrule m (go) (multiple (a (x ?v))) (b (y ?v)) => (printout t "m " ?v crlf))
                        (assert (go))
                        (assert (a (x 1)))
                        (assert (a (x 2)))
                        (assert (b (y 7)))
                        (fire)
                        """));
        assertEquals(
                "x=right",
                run(
                        """
                        (deftemplate go (slot n))
                        (deftemplate p (slot a))
                        (deftemplate q (slot z) (slot v))
                        (defrule r (go) (not (p (a ?x&:(> ?x 100)))) (q (z ?z) (v ?x))
                          => (printout t "x=" ?x crlf))
                        (assert (go))
                        (assert (q (z wrong) (v right)))
                        (fire)
                        """));
    }

    // ---- 1.2: a repeated variable keeps its equality when the repeat carries a predicate

    @Test
    public void repeatedVariableWithPredicateOrChainKeepsEquality() {
        assertEquals(
                "r2 0 5|r1 5|r3 5|r1 5|r2 5 1|r3 5",
                run(
                        """
                        (deftemplate p (slot a) (slot b) (slot c))
                        (defrule r1 (p (a ?x) (b ?x&:(> ?x 1))) => (printout t "r1 " ?x crlf))
                        (defrule r2 (p (c ?y) (a ?x) (b ?x&~?y)) => (printout t "r2 " ?x " " ?y crlf))
                        (defrule r3 (p (b ?x&:(> ?x 1)) (a ?x)) => (printout t "r3 " ?x crlf))
                        (assert (p (a 5) (b 7) (c 1)))
                        (assert (p (a 5) (b 5) (c 1)))
                        (assert (p (a 5) (b 5) (c 5)))
                        (assert (p (a 0) (b 0) (c 5)))
                        (fire)
                        """));
    }

    // ---- 1.3: a two-variable predicate that does not name the slot's variable

    @Test
    public void predicateOnTwoOtherVariablesComparesThem() {
        assertEquals(
                "r2 1 3 0|r3 1 9|r4 1 9",
                run(
                        """
                        (deftemplate a (slot x) (slot z))
                        (deftemplate b (slot y) (slot lo) (slot hi))
                        (defrule r1 (a (x ?x) (z ?z)) (b (y ?y&:(> ?x ?z)))
                          => (printout t "r1 " ?x " " ?z " " ?y crlf))
                        (defrule r2 (a (x ?x)) (b (lo ?lo) (hi ?hi&:(> ?lo ?x)))
                          => (printout t "r2 " ?x " " ?lo " " ?hi crlf))
                        (defrule r3 (a (x ?x)) (b (y ?y&:(> ?y ?x))) => (printout t "r3 " ?x " " ?y crlf))
                        (defrule r4 (a (x ?x)) (b (y ?y&:(< ?x ?y))) => (printout t "r4 " ?x " " ?y crlf))
                        (assert (a (x 1) (z 5)))
                        (assert (b (y 9) (lo 0) (hi 100)))
                        (assert (b (y 0) (lo 3) (hi 0)))
                        (fire)
                        """));
    }

    // ---- 1.4: ~?a&~?b on two variables of the same pattern tests both

    @Test
    public void chainOfTwoSamePatternVariablesTestsBoth() {
        assertEquals(
                "r 3|d 3|r 1|d 1|e 1|e 2",
                run(
                        """
                        (deftemplate t (slot a) (slot b) (slot c))
                        (deftemplate u (slot v))
                        (defrule r (t (a ?y) (b ?z) (c ?x&~?y&~?z)) => (printout t "r " ?x crlf))
                        (defrule d (t (a ?a) (b ?b) (c ?c&~?a&~?b)) => (printout t "d " ?c crlf))
                        (defrule e (u (v ?v)) (t (a ?a) (c ?c&~?a&~?v)) => (printout t "e " ?c crlf))
                        (assert (t (a 1) (b 2) (c 2)))
                        (assert (t (a 1) (b 2) (c 1)))
                        (assert (t (a 1) (b 2) (c 3)))
                        (fire)
                        (assert (u (v 3)))
                        (assert (t (a 0) (b 0) (c 1)))
                        (fire)
                        """));
    }

    // ---- 2.2: alpha nodes on different fields of a multislot are not shared

    @Test
    public void multifieldFieldTestsAreNotShared() {
        assertEquals(
                "second|aab",
                run(
                        """
                        (deftemplate t (multislot items))
                        (defrule first (t (items a|b ?)) => (printout t "first" crlf))
                        (defrule second (t (items ? a|b)) => (printout t "second" crlf))
                        (assert (t (items x a)))
                        (fire)
                        (defrule aba (t (items ?x ?y ?x)) => (printout t "aba" crlf))
                        (defrule aab (t (items ?x ?x ?y)) => (printout t "aab" crlf))
                        (assert (t (items p p q)))
                        (fire)
                        """));
    }

    // ---- 2.3: a number and a string of the same text do not share an alpha node

    @Test
    public void numberAndStringLiteralsDoNotShareANode() {
        assertEquals(
                "str|num|ostr|onum",
                run(
                        """
                        (deftemplate t (slot x))
                        (deftemplate u (slot x))
                        (defrule num (t (x 1)) => (printout t "num" crlf))
                        (defrule str (t (x "1")) => (printout t "str" crlf))
                        (assert (t (x "1")))
                        (fire)
                        (assert (t (x 1)))
                        (fire)
                        (defrule onum (u (x 1|2)) => (printout t "onum" crlf))
                        (defrule ostr (u (x "1"|"2")) => (printout t "ostr" crlf))
                        (assert (u (x "2")))
                        (fire)
                        (assert (u (x 2)))
                        (fire)
                        """));
    }

    // ---- 3.2: duplicate facts and modify-no-change compare numbers by value

    @Test
    public void duplicatesCompareNumbersByValue() {
        assertEquals(
                "2 2 2 3 4|1",
                run(
                        """
                        (deftemplate t (slot x))
                        (printout t (assert (t (x 2.5))) " " (assert (t (x 2.50))) " "
                          (assert (t (x 2.5000))) " ")
                        (printout t (assert (t (x 3))) " " (assert (t (x 3.0))) crlf)
                        (deftemplate p (slot price))
                        (defrule norm ?f <- (p (price ?v)) => (modify ?f (price (* ?v 1.0))))
                        (assert (p (price 2.5)))
                        (printout t (fire 10) crlf)
                        """));
        assertEquals(
                "2 2",
                run(
                        """
                        (deftemplate t (slot x))
                        (printout t (assert (t (x 3))) " " (assert (t (x (str-length "abc")))) crlf)
                        """));
    }

    // ---- 5.1: modify of a shadow fact converts numbers and evaluates calls

    @Test
    public void modifyOfAShadowFactSetsTheProperty() {
        assertEquals(
                "woolfel.examples.model.Account|fired|40|3 xy",
                run(
                        """
                        (defclass woolfel.examples.model.Account)
                        (bind ?a (new woolfel.examples.model.Account))
                        (definstance ?a woolfel.examples.model.Account)
                        (defrule older ?f <- (woolfel.examples.model.Account (age 0))
                          => (printout t "fired" crlf) (modify ?f (age 40)))
                        (fire 3)
                        (printout t (get-member ?a age) crlf)
                        (defrule calc ?f <- (woolfel.examples.model.Account (age 40))
                          => (modify ?f (age (+ 1 2)) (first (sym-cat x y))))
                        (fire 3)
                        (printout t (get-member ?a age) " " (get-member ?a first) crlf)
                        """));
    }

    // ---- 3.3: duplicate after modify copies the modified fact

    @Test
    public void duplicateAfterModifyCopiesTheNewValues() {
        assertEquals(
                "1|f-2 (t (x 2) (y 0) )|f-3 (t (x 2) (y 9) )|for a total of 3",
                run("""
                (deftemplate t (slot x) (slot y))
                (defrule r ?f <- (t (x 1)) => (modify ?f (x 2)) (duplicate ?f (y 9)))
                (assert (t (x 1) (y 0)))
                (printout t (fire 10) crlf)
                (facts)
                """)
                        .replace("f-1 (_initialFact)|", ""));
        assertEquals(
                "mod3 4",
                run(
                        """
                        (deftemplate p (slot x) (slot y))
                        (defrule mod3 ?f <- (p (x 1) (y 2))
                          => (modify ?f (y 3)) (modify ?f (y 4))
                             (printout t "mod3 " (fact-slot-value ?f y) crlf))
                        (assert (p (x 1) (y 2)))
                        (fire)
                        """));
    }

    // ---- 3.4: reset with Java objects

    @Test
    public void resetWithObjectsLeavesNoStaleActivation() {
        assertEquals(
                "0",
                run("""
                (defclass woolfel.examples.model.Account)
                (deftemplate d (slot s))
                (deffacts init (d (s "active")))
                (defrule no-acct (d (s ?s)) (not (woolfel.examples.model.Account (status ?s)))
                  => (printout t "no account " ?s crlf))
                (bind ?a (new woolfel.examples.model.Account))
                (set-member ?a status "active")
                (definstance ?a woolfel.examples.model.Account)
                (reset)
                (printout t (fire) crlf)
                """)
                        .replace("woolfel.examples.model.Account|", ""));
        assertEquals(
                "f-3 nil|f-4 (_initialFact)|f-5 (go (on \"yes\") )|for a total of 3",
                run("""
                (defclass woolfel.examples.model.Account)
                (deftemplate go (slot on))
                (deffacts boot (go (on "yes")))
                (defrule purge (declare (no-agenda TRUE)) (go (on "yes"))
                  ?a <- (woolfel.examples.model.Account (status "closed")) => (retract ?a))
                (bind ?a1 (new woolfel.examples.model.Account))
                (set-member ?a1 status "closed")
                (bind ?a2 (new woolfel.examples.model.Account))
                (definstance ?a1 woolfel.examples.model.Account)
                (definstance ?a2 woolfel.examples.model.Account)
                (reset)
                (facts)
                """)
                        .replace("woolfel.examples.model.Account|", "")
                        .replaceAll("\\(woolfel.*\\(status (\\w+)\\).*?\\)\\s*\\)", "$1"));
    }

    // ---- 2.4: no-agenda rules

    @Test
    public void noAgendaRulesFireOnceTheChangeHasPropagated() {
        assertEquals(
                "found b",
                run(
                        """
                        (deftemplate t (multislot items))
                        (defrule r (declare (no-agenda TRUE)) (t (items $? b $?))
                          => (printout t "found b" crlf))
                        (assert (t (items a b c)))
                        """));
        assertEquals(
                "f-2 (a (v 1) )|f-3 (a (v 7) )|f-4 (b (v 1) )|f-5 (a (v 2) )|for a total of 5",
                run("""
                (deftemplate a (slot v))
                (deftemplate b (slot v))
                (defrule chain (declare (no-agenda TRUE) (effective-date "01/01/2000 00:00"))
                  (a (v ?x)) (b (v ?x)) => (assert (a (v (+ ?x 1)))))
                (assert (a (v 1)))
                (assert (a (v 7)))
                (assert (b (v 1)))
                (facts)
                """)
                        .replace("f-1 (_initialFact)|", ""));
        assertEquals(
                "--retract--|lonely 1|--assert--",
                run(
                        """
                        (deftemplate a (slot x))
                        (deftemplate b (slot x))
                        (defrule lonely (declare (no-agenda TRUE)) (a (x ?x)) (not (b (x ?x)))
                          => (printout t "lonely " ?x crlf))
                        (assert (b (x 1)))
                        (assert (a (x 1)))
                        (printout t "--retract--" crlf)
                        (retract 2)
                        (printout t "--assert--" crlf)
                        (assert (b (x 1)))
                        """));
        assertEquals(
                "fired",
                run(
                        """
                        (deftemplate a (slot v))
                        (deftemplate b (slot v))
                        (defrule r (declare (no-agenda TRUE)) (exists (a)) (b)
                          => (printout t "fired" crlf))
                        (bind ?a1 (assert (a (v 1))))
                        (assert (a (v 2)))
                        (retract ?a1)
                        (assert (b (v 1)))
                        """));
    }

    // ---- 2.5: <<= runs only for matches that fired, and honours an effective date alone

    @Test
    public void modificationActionsRunOnlyForFiredMatches() {
        assertEquals(
                "add b|remove b",
                run(
                        """
                        (deftemplate item (slot name))
                        (deftemplate block (slot name))
                        (defrule track (item (name ?n)) (not (block (name ?n)))
                          => (printout t "add " ?n crlf) <<= (printout t "remove " ?n crlf))
                        (assert (block (name a)))
                        (bind ?i (assert (item (name a))))
                        (fire)
                        (retract ?i)
                        (fire)
                        (bind ?j (assert (item (name b))))
                        (fire)
                        (retract ?j)
                        (fire)
                        """));
        assertEquals(
                "",
                run(
                        """
                        (deftemplate a (slot v))
                        (defrule later (declare (effective-date "01/01/2099 00:00")) (a (v ?x))
                          => (printout t "fired " ?x crlf) <<= (printout t "undo" crlf))
                        (assert (a (v 1)))
                        (fire)
                        (retract 2)
                        (fire)
                        """));
    }

    // ---- 2.6: remember-alpha FALSE rules see older facts and fire once

    @Test
    public void rememberAlphaFalseSeesOlderFacts() {
        assertEquals(
                "0|r 1",
                run(
                        """
                        (deftemplate a (slot v))
                        (deftemplate b (slot v) (slot k))
                        (bind ?b (assert (b (v 1) (k x))))
                        (assert (a (v 1)))
                        (defrule r (declare (remember-alpha FALSE)) (a (v ?v)) (not (b (v ?v) (k x)))
                          => (printout t "r " ?v crlf))
                        (printout t (fire) crlf)
                        (retract ?b)
                        (fire)
                        """));
        assertEquals(
                "s 2",
                run(
                        """
                        (deftemplate a (slot v) (slot k))
                        (assert (a (v 2) (k x)))
                        (assert (a (v 3) (k y)))
                        (defrule s (declare (remember-alpha FALSE)) (a (v ?v) (k x|z))
                          => (printout t "s " ?v crlf))
                        (fire)
                        """));
    }

    // ---- 2.7: a slot matched against a fact-address variable

    @Test
    public void slotMatchesAFactAddressVariable() {
        assertEquals(
                "linked 1",
                run(
                        """
                        (deftemplate a (slot v))
                        (deftemplate b (slot ref))
                        (defrule mk ?f <- (a (v 1)) => (assert (b (ref ?f))))
                        (defrule link ?f <- (a (v ?v)) (b (ref ?f)) => (printout t "linked " ?v crlf))
                        (assert (a (v 1)))
                        (assert (a (v 2)))
                        (fire)
                        """));
    }

    // ---- 6.1: a query join with no shared variable starts empty on every run

    @Test
    public void queryCrossJoinDoesNotKeepOldRows() {
        assertEquals(
                "1 1 0",
                run(
                        """
                        (deftemplate a (slot x))
                        (deftemplate b (slot y))
                        (assert (a (x 1)))
                        (assert (b (y 2)))
                        (defquery q (declare (variables ?x)) (a (x ?x)) (b (y ?y)))
                        (printout t (length$ (run-query q 1)) " " (length$ (run-query q 1)) " "
                          (length$ (run-query q 3)) crlf)
                        """));
    }

    // ---- 6.2: a defquery that opens with (not ...)

    @Test
    public void queryOpeningWithNotIsNegated() {
        assertEquals(
                "1 1|0 0 1",
                run(
                        """
                        (deftemplate a (slot x))
                        (deftemplate b (slot y))
                        (assert (a (x 1)))
                        (defquery q2 (declare (variables ?x)) (not (b (y 5))) (a (x ?x)))
                        (defquery q6 (declare (variables ?y)) (not (b (y ?y))))
                        (printout t (length$ (run-query q2 1)) " " (length$ (run-query q6 5)) crlf)
                        (assert (b (y 5)))
                        (printout t (length$ (run-query q2 1)) " " (length$ (run-query q6 5)) " "
                          (length$ (run-query q6 4)) crlf)
                        """));
    }

    // ---- 6.3: a negated literal in a defquery or defgraphquery

    @Test
    public void negatedLiteralInQueries() {
        assertEquals(
                "0 1|2",
                run(
                        """
                        (deftemplate pet (slot kind) (slot owner))
                        (assert (pet (kind dog) (owner ann)))
                        (assert (pet (kind cat) (owner bob)))
                        (defquery q3 (declare (variables ?o)) (pet (kind ~dog) (owner ?o)))
                        (printout t (length$ (run-query q3 ann)) " " (length$ (run-query q3 bob)) crlf)
                        (defgraphquery g (declare (variables ?l)) (Node (nodeType ~noun) (label ?x)))
                        (bind ?g (load-graph ./samples/graphquery/graphdata.clp))
                        (printout t (length$ (run-graph-query ?g g x)) crlf)
                        """));
    }

    // ---- 6.4: query tests use CLIPS truth; a negated test passes the tuples it is false for

    @Test
    public void queryTestsUseClipsTruth() {
        assertEquals(
                "1 1|1",
                run(
                        """
                        (deftemplate n (slot k) (slot v))
                        (assert (n (k a) (v 5)))
                        (assert (n (k a) (v 20)))
                        (defquery q4 (declare (variables ?k)) (n (k ?k) (v ?v)) (not (> ?v 10)))
                        (defquery q4b (declare (variables ?k)) (n (k ?k) (v ?v)) (test (not (< ?v 10))))
                        (printout t (length$ (run-query q4 a)) " " (length$ (run-query q4b a)) crlf)
                        (deftemplate m (slot k) (multislot items))
                        (assert (m (k a) (items x y)))
                        (defquery q5 (declare (variables ?k)) (m (k ?k) (items $?i)) (test (member$ y ?i)))
                        (printout t (length$ (run-query q5 a)) crlf)
                        """));
    }

    // ---- 6.5: | and & in a query match symbols

    @Test
    public void queryOrAndConnectivesMatchSymbols() {
        assertEquals(
                "110 001",
                run(
                        """
                        (deftemplate pet (slot kind) (slot owner))
                        (assert (pet (kind dog) (owner ann)))
                        (assert (pet (kind cat) (owner bob)))
                        (assert (pet (kind cow) (owner cy)))
                        (defquery q1 (declare (variables ?o)) (pet (kind dog|cat) (owner ?o)))
                        (defquery q2 (declare (variables ?o)) (pet (kind ~dog&~cat) (owner ?o)))
                        (printout t (length$ (run-query q1 ann)) (length$ (run-query q1 bob))
                          (length$ (run-query q1 cy)) " " (length$ (run-query q2 ann))
                          (length$ (run-query q2 bob)) (length$ (run-query q2 cy)) crlf)
                        """));
    }

    // ---- 1.6: connectives mixing & and |, a variable or a call in a | chain

    @Test
    public void connectivesMixingAndOr() {
        assertEquals(
                "c4 9|c5 green|c5 blue|c1 blue|c4 2|c7 2|c1 red|c4 0",
                run(
                        """
                        (deftemplate p (slot n) (slot v))
                        (defrule c1 (p (n ?n&red|blue)) => (printout t "c1 " ?n crlf))
                        (defrule c4 (p (v ?v&:(> ?v 1)|0)) => (printout t "c4 " ?v crlf))
                        (defrule c5 (p (n ?n&~red)) (p (v ?n|9)) => (printout t "c5 " ?n crlf))
                        (defrule c7 (p (v ?v&1|2|3)) => (printout t "c7 " ?v crlf))
                        (assert (p (n red) (v 0)))
                        (assert (p (n blue) (v 2)))
                        (assert (p (n green) (v 9)))
                        (fire)
                        """));
        assertEquals(
                "c5 blue|c8 blue|c5 blue|c8 blue|d2 3",
                run(
                        """
                        (deftemplate p (slot n) (slot v))
                        (deftemplate q (slot w))
                        (defrule c5 (p (n ?n)) (q (w ?n|9)) => (printout t "c5 " ?n crlf))
                        (defrule c8 (p (n ?n)) (q (w 9|?n)) => (printout t "c8 " ?n crlf))
                        (defrule d2 (p (v ?v&:(> ?v 1)&:(< ?v 5))) => (printout t "d2 " ?v crlf))
                        (assert (p (n blue) (v 3)))
                        (assert (q (w 9)))
                        (assert (q (w blue)))
                        (fire)
                        """));
    }

    // ---- 1.19: a pattern predicate that reads a variable nothing binds

    @Test
    public void predicateOnAnUnboundVariableIsRejected() {
        IllegalArgumentException e =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                run(
                                        """
                                        (deftemplate p (slot n) (slot v))
                                        (defrule u1 (p (v ?v&:(> ?v ?zz))) => (printout t "u1" crlf))
                                        """));
        assertEquals("variable ?zz is used before it is bound", e.getMessage());
        assertEquals(
                "u2 5",
                run(
                        """
                        (deftemplate p (slot n) (slot v))
                        (defrule u2 (p (n ?n) (v ?v&:(> ?v ?n))) => (printout t "u2 " ?v crlf))
                        (assert (p (n 1) (v 5)))
                        (assert (p (n 9) (v 5)))
                        (fire)
                        """));
    }

    // ---- 1.7: a call among the values of a multislot

    @Test
    public void callsInMultislotValueLists() {
        assertEquals(
                "f-1 (_initialFact)|f-2 (m (l 2 4) )|f-3 (t (k 10) )|f-4 (c (n 3) (items 3 2 1 a) )"
                        + "|f-5 (m (l 10 11 end) )|f-6 (c (n 9) (items \"y1\" p q) )"
                        + "|for a total of 6",
                run(
                        """
                        (deftemplate m (multislot l))
                        (deftemplate t (slot k))
                        (deftemplate c (slot n) (multislot items))
                        (assert (m (l (+ 1 1) (+ 2 2))))
                        (defrule r (t (k ?k)) => (assert (m (l ?k (+ ?k 1) end))))
                        (defrule bump ?f <- (c (n ?n&:(< ?n 3)) (items $?r))
                          => (modify ?f (n (+ ?n 1)) (items (+ ?n 1) $?r)))
                        (assert (t (k 10)))
                        (assert (c (n 0) (items a)))
                        (fire)
                        (bind ?f (assert (c (n 9) (items x))))
                        (modify ?f (items (str-cat "y" 1) (create$ p q)))
                        (facts)
                        """));
    }

    // ---- 3.6: focus pushes its modules, reset puts MAIN in focus, the strategy is global

    @Test
    public void focusResetAndStrategy() {
        assertEquals(
                "TRUE|rm 1|r2 1|M2",
                run(
                        """
                        (deftemplate p (slot a))
                        (defrule MAIN::rm (p (a ?a)) => (printout t "rm " ?a crlf))
                        (defmodule M2)
                        (defrule M2::r2 (p (a ?a)) => (printout t "r2 " ?a crlf))
                        (assert (p (a 1)))
                        (printout t (focus MAIN) crlf)
                        (fire)
                        (printout t (focus) crlf)
                        """));
        assertEquals(
                "start 1|MAIN",
                run(
                        """
                        (deftemplate go (slot x))
                        (defrule start (go (x ?x)) => (printout t "start " ?x crlf))
                        (deffacts boot (go (x 1)))
                        (defmodule B)
                        (reset)
                        (fire)
                        (printout t (focus) crlf)
                        """));
        assertEquals(
                "1|2",
                run(
                        """
                        (deftemplate t (slot x))
                        (defrule r (t (x ?x)) => (printout t ?x crlf))
                        (defmodule B)
                        (set-strategy breadth)
                        (set-focus MAIN)
                        (assert (t (x 1)))
                        (assert (t (x 2)))
                        (fire)
                        """));
    }

    // ---- 4.1: readline answers the symbol EOF at the end

    @Test
    public void readlineAnswersTheEofSymbol() {
        assertEquals(
                "TRUE TRUE TRUE",
                run(
                        """
                        (open "/dev/null" in "r")
                        (printout t (eq (readline in) EOF) " " (symbolp (readline in)) " "
                          (eq (read in) EOF) crlf)
                        (close in)
                        """));
    }

    // ---- 4.2: (bind) of a pattern variable in the actions is seen by every later read

    @Test
    public void reboundPatternVariableIsSeenEverywhere() {
        assertEquals(
                "11 11|w 13|q 13",
                run(
                        """
                        (deftemplate p (slot x))
                        (deftemplate q (slot y))
                        (defrule r (p (x ?x))
                          =>
                          (bind ?x (+ ?x 10))
                          (printout t ?x " " (+ ?x 0) crlf)
                          (while (< ?x 13) (bind ?x (+ ?x 1)))
                          (printout t "w " ?x crlf)
                          (assert (q (y ?x))))
                        (defrule s (q (y ?y)) => (printout t "q " ?y crlf))
                        (assert (p (x 1)))
                        (fire)
                        """));
    }

    // ---- 5.2: call and new take ordinary arguments

    @Test
    public void callAndNewTakeOrdinaryArguments() {
        assertEquals(
                "3 7|5 2 ab|x2.5abc",
                run("""
                (defclass woolfel.examples.model.Account account)
                (bind ?acc (new woolfel.examples.model.Account))
                (call ?acc setAge (+ 1 2))
                (printout t (get-member ?acc age) " ")
                (call ?acc setAge 7)
                (printout t (get-member ?acc age) crlf)
                (bind ?l (new java.util.ArrayList 10))
                (call ?l add 3)
                (call ?l add (str-cat "a" "b"))
                (printout t (new java.lang.Integer 5) " " (call ?l size) " " (call ?l get 1) crlf)
                (bind ?s (new java.lang.StringBuilder "x"))
                (call ?s append 2.5)
                (call ?s append abc)
                (printout t (call ?s toString) crlf)
                """)
                        .replace("account|", ""));
        IllegalArgumentException e =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> run("(call (new java.util.ArrayList) nosuch 1)"));
        assertEquals("call: java.util.ArrayList has no method nosuch taking [1]", e.getMessage());
    }

    // ---- 6.8: rows already in a cube are indexed for a cubequery defined after them

    @Test
    public void cubeRowsBeforeTheQueryAreIndexed() {
        assertEquals(
                "S|east 15",
                run(
                        """
                        (deftemplate sale (slot region) (slot amount))
                        (deftemplate ask (slot region))
                        (defcube S <- (sale (region ?r) (amount ?a)) (dimension Region ?r) (Total (sum ?a)))
                        (assert (sale (region east) (amount 10)))
                        (assert (sale (region east) (amount 5)))
                        (defrule rep (ask (region ?r)) ?c <- (cubequery (S (Region ?r) (Total ?t)))
                          => (printout t ?r " " ?t crlf))
                        (assert (ask (region east)))
                        (fire)
                        """));
    }

    // ---- 1.8: slot names that are words the grammar reserves

    @Test
    public void keywordSlotNames() {
        assertEquals(
                "r 3 2|f-1 (_initialFact)|f-2 (vehicle (type bus) (test 4) (default a b) )"
                        + "|for a total of 2",
                run(
                        """
                        (deftemplate vehicle (slot type) (slot test (type INTEGER) (default 3))
                          (multislot default))
                        (defrule r (vehicle (type car) (test ?t) (default $?d))
                          => (printout t "r " ?t " " (length$ ?d) crlf))
                        (bind ?f (assert (vehicle (type car) (default a b))))
                        (fire)
                        (modify ?f (type bus) (test 4))
                        (facts)
                        """));
    }

    // ---- 1.9: ?f <- inside or and and

    @Test
    public void factAddressInsideOrAndAnd() {
        assertEquals(
                "gone|s 3 9|gone|FALSE FALSE",
                run(
                        """
                        (deftemplate a (slot x))
                        (deftemplate b (slot x))
                        (defrule r (or ?f <- (a (x 1)) ?f <- (b (x 1))) => (retract ?f) (printout t "gone" crlf))
                        (defrule s (and ?g <- (a (x 2)) (b (x ?y&9))) => (printout t "s " (fact-index ?g) " " ?y crlf))
                        (assert (a (x 1)))
                        (assert (a (x 2)))
                        (assert (b (x 9)))
                        (assert (b (x 1)))
                        (fire)
                        (printout t (fact-existp 2) " " (fact-existp 5) crlf)
                        """));
    }

    // ---- 1.10: only and multiple over several patterns count combinations

    @Test
    public void onlyAndMultipleCountCombinations() {
        assertEquals(
                "one for 1|exactly one|--|several|one for 2|--|exactly one",
                run(
                        """
                        (deftemplate a (slot x))
                        (deftemplate b (slot x))
                        (deftemplate k (slot x))
                        (defrule r (only (a (x ?x)) (b (x ?x))) => (printout t "exactly one" crlf))
                        (defrule m (multiple (a (x ?x)) (b (x ?x))) => (printout t "several" crlf))
                        (defrule kk (k (x ?k)) (only (a (x ?k)) (b (x ?k)))
                          => (printout t "one for " ?k crlf))
                        (assert (a (x 1)))
                        (assert (a (x 2)))
                        (assert (b (x 1)))
                        (assert (k (x 1)))
                        (assert (k (x 2)))
                        (fire)
                        (printout t "--" crlf)
                        (assert (b (x 2)))
                        (fire)
                        (printout t "--" crlf)
                        (retract 4)
                        (fire)
                        """));
    }

    // ---- 1.11: an or rule is defined whole or not at all

    @Test
    public void orRuleIsDefinedWholeOrNotAtAll() {
        String out =
                run(
                        """
                        (deftemplate a (slot x))
                        (defrule r (or (a (x 1)) (a (zz 2))) => (printout t "fired" crlf))
                        (assert (a (x 1)))
                        (fire)
                        (defrule s (or (a (x 1)) (a (x 2))) => (printout t "old" crlf))
                        (defrule s (or (a (zz 1)) (a (x 2))) => (printout t "new" crlf))
                        (assert (a (x 2)))
                        (fire)
                        """);
        assertEquals(
                "Rule r&2 was not added. Invalid slot name. Please make sure the slot is correct."
                        + " zz slot does not exist.|Rule s&1 was not added. Invalid slot name."
                        + " Please make sure the slot is correct. zz slot does not exist.|old|old",
                out);
    }

    // ---- 1.12: a predicate join in a not reads the other variables of its pattern

    @Test
    public void notPredicateJoinReadsItsPatternsVariables() {
        assertEquals(
                "no wide b 9",
                run(
                        """
                        (deftemplate a (slot x))
                        (deftemplate b (slot lo) (slot hi))
                        (defrule r (a (x ?x)) (not (b (lo ?lo) (hi ?hi&:(> (- ?hi ?lo) ?x))))
                          => (printout t "no wide b " ?x crlf))
                        (assert (b (lo 8) (hi 9)))
                        (assert (b (lo 1) (hi 9)))
                        (assert (a (x 5)))
                        (assert (a (x 9)))
                        (fire)
                        """));
    }

    // ---- 1.13: not around or, not and test

    @Test
    public void notAroundOrNotAndTest() {
        assertEquals(
                "neither|r2|r4|--|some a2|--",
                run(
                        """
                        (deftemplate go (slot n))
                        (deftemplate a (slot x))
                        (deftemplate b (slot x))
                        (defrule r (go) (not (or (a (x 1)) (b (x 1)))) => (printout t "neither" crlf))
                        (defrule r2 (go) (not (test (> 1 2))) => (printout t "r2" crlf))
                        (defrule r3 (go) (not (not (a (x 2)))) => (printout t "some a2" crlf))
                        (defrule r4 (go) (not (or (and (a (x 3)) (b (x 3))) (test (> 1 5))))
                          => (printout t "r4" crlf))
                        (assert (go))
                        (fire)
                        (printout t "--" crlf)
                        (assert (a (x 2)))
                        (fire)
                        (printout t "--" crlf)
                        (assert (b (x 1)))
                        (fire)
                        """));
    }

    // ---- 1.14: exists, only and multiple around one element that is not a pattern

    @Test
    public void quantifierAroundANonPattern() {
        assertEquals(
                "no b1|test holds|only test|--",
                run(
                        """
                        (deftemplate go (slot n))
                        (deftemplate b (slot x))
                        (defrule e1 (go) (exists (not (b (x 1)))) => (printout t "no b1" crlf))
                        (defrule e2 (go) (exists (test (> 2 1))) => (printout t "test holds" crlf))
                        (defrule o1 (go) (only (test (> 2 1))) => (printout t "only test" crlf))
                        (defrule m1 (go) (multiple (test (> 2 1))) => (printout t "never" crlf))
                        (assert (go))
                        (fire)
                        (printout t "--" crlf)
                        (assert (b (x 1)))
                        (fire)
                        """));
    }

    // ---- 1.20: (not (exists ...))

    @Test
    public void notExists() {
        assertEquals(
                "no b1|no pair|--",
                run(
                        """
                        (deftemplate go (slot n))
                        (deftemplate a (slot x))
                        (deftemplate b (slot x))
                        (defrule r (go) (not (exists (b (x 1)))) => (printout t "no b1" crlf))
                        (defrule r2 (go) (not (exists (a (x ?v)) (b (x ?v))))
                          => (printout t "no pair" crlf))
                        (assert (go))
                        (fire)
                        (printout t "--" crlf)
                        (assert (b (x 1)))
                        (assert (a (x 1)))
                        (fire)
                        """));
    }

    // ---- 1.15: an or rule written M::r is the group r of module M

    @Test
    public void orRuleInAModuleIsNamedWithoutTheModule() {
        assertEquals(
                "new|TRUE|FALSE",
                run(
                        """
                        (defmodule M)
                        (deftemplate a (slot x))
                        (defrule M::r (or (a (x 1)) (a (x 2))) => (printout t "old" crlf))
                        (defrule M::r (a (x 1)) => (printout t "new" crlf))
                        (assert (a (x 1)))
                        (fire)
                        (defrule M::s (or (a (x 1)) (a (x 2))) => (printout t "s" crlf))
                        (printout t (undefrule s) crlf)
                        (printout t (undefrule s) crlf)
                        """));
    }

    // ---- 1.21: the rule functions take M::name

    @Test
    public void ruleFunctionsTakeModuleQualifiedNames() {
        assertEquals(
                "TRUE|FALSE|FALSE|TRUE|FALSE",
                run(
                        """
                        (deftemplate a (slot x))
                        (defrule MAIN::u (a (x 1)) => (printout t "u" crlf))
                        (defmodule M)
                        (defrule M::r (or (a (x 1)) (a (x 2))) => (printout t "r" crlf))
                        (printout t (undefrule MAIN::u) crlf)
                        (printout t (undefrule MAIN::u) crlf)
                        (printout t (undefrule X::r) crlf)
                        (set-focus MAIN)
                        (printout t (undefrule M::r) crlf)
                        (printout t (undefrule M::r) crlf)
                        """));
    }

    // ---- 1.16: a defglobal whose value is a global

    @Test
    public void defglobalValueMayBeAGlobal() {
        assertEquals(
                "5 5|nil 6 7|5 5",
                run(
                        """
                        (defglobal ?*b* = 5)
                        (defglobal ?*a* = ?*b*)
                        (printout t ?*a* " " ?*b* crlf)
                        (defglobal ?*c* ?*d* = (+ ?*b* 1) ?*e* 7)
                        (printout t ?*c* " " ?*d* " " ?*e* crlf)
                        (defglobal ?*f* = ?*b* ?*g* = ?*a*)
                        (printout t ?*f* " " ?*g* crlf)
                        """));
    }

    // ---- 1.17: slot types are checked

    @Test
    public void slotTypesAreChecked() {
        String tmpl =
                "(deftemplate t (slot i (type INTEGER)) (slot s (type STRING))"
                        + " (slot f (type FLOAT)) (slot b (type BOOLEAN)) (slot o))\n";
        assertThrows(IllegalArgumentException.class, () -> run(tmpl + "(assert (t (i abc)))"));
        assertThrows(IllegalArgumentException.class, () -> run(tmpl + "(assert (t (i 1.5)))"));
        assertThrows(IllegalArgumentException.class, () -> run(tmpl + "(assert (t (s 12)))"));
        assertEquals(
                "f-2 (t (i 3) (s \"abc\") (f 2.0) (b TRUE) (o 12) )|for a total of 2",
                run(tmpl
                                + """
                                (assert (t (f 2) (s abc) (i 3.0) (b TRUE) (o 12)))
                                (facts)
                                """)
                        .replace("f-1 (_initialFact)|", ""));
        // a modify to a value of the wrong type leaves the fact as it was
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        run(
                                tmpl
                                        + """
                                        (assert (t (i 3)))
                                        (defrule m ?x <- (t (i 3)) => (modify ?x (i "x")))
                                        (fire)
                                        """));
    }

    // ---- 1.18: smaller compiler defects

    @Test
    public void temporalPatternsCompileLikePatterns() {
        assertEquals(
                "same 3|m 5|gt 1",
                run(
                        """
                        (deftemplate go (slot n))
                        (deftemplate p (slot a) (slot b) (multislot m))
                        (defrule r (go) (temporal (declare ?tv (relative-time 100)) (p (a ?x) (b ?x)))
                          => (printout t "same " ?x crlf))
                        (defrule r2 (go) (temporal (declare ?tv (relative-time 100)) (p (m x ?y)))
                          => (printout t "m " ?y crlf))
                        (defrule r3 (go)
                          (temporal (declare ?tv (relative-time 100)) (p (a ?x) (b ?y&:(> ?y ?x))))
                          => (printout t "gt " ?x crlf))
                        (assert (go))
                        (assert (p (a 1) (b 2) (m x 5)))
                        (assert (p (a 3) (b 3) (m y 6)))
                        (fire)
                        """));
    }

    @Test
    public void queryPredicateJoinsCallTheFunction() {
        assertEquals(
                "1 1 2 2",
                run(
                        """
                        (deftemplate aa (slot k) (slot x))
                        (deftemplate bb (slot w) (slot z))
                        (assert (aa (k k1) (x 5)))
                        (assert (bb (w 5) (z 1)))
                        (assert (bb (w 3) (z 9)))
                        (defquery q9 (declare (variables ?k))
                          (aa (k ?k) (x ?x)) (bb (w ?w&:(> (+ ?w 1) ?x))))
                        (defquery q10 (declare (variables ?k))
                          (aa (k ?k) (x ?x)) (bb (w ?w&:(<= ?x ?w 10))))
                        (defquery q11 (declare (variables ?k))
                          (aa (k ?k) (x ?x)) (bb (z ?z) (w ?w&:(> (+ ?w ?z) ?x))))
                        (defquery q12 (declare (variables ?k))
                          (aa (k ?k) (x ?x)) (bb (w ?w&:(< ?x (* ?w 2)))))
                        (printout t (length$ (run-query q9 k1)) " " (length$ (run-query q10 k1))
                          " " (length$ (run-query q11 k1)) " " (length$ (run-query q12 k1)) crlf)
                        """));
    }

    @Test
    public void unboundActionVariableAndUnknownDeffactsTemplate() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        run(
                                """
                                (deftemplate st (multislot items) (slot n))
                                (defrule push ?f <- (st (n 3)) => (modify ?f (items x $?nothing y)))
                                (assert (st (n 3)))
                                (fire)
                                """));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        run(
                                """
                                (deftemplate st (multislot items) (slot n))
                                (defrule p (st (n 1)) => (assert (st (items x $?nothing y) (n 2))))
                                (assert (st (n 1)))
                                (fire)
                                """));
        assertThrows(
                IllegalArgumentException.class,
                () -> run("(deftemplate a (slot x))\n(deffacts d1 (zz (x 1)))"));
        assertThrows(
                IllegalArgumentException.class,
                () -> run("(deftemplate a (slot x))\n(deffacts d2 (a (y 1)))"));
    }

    // ---- 1.22: an asserted multislot's variables beside a variable single slot

    @Test
    public void multislotVariablesBesideAVariableSlot() {
        assertEquals(
                "f-3 (st (items x a 7 y) (n 7) )|f-4 (st (items x 7 y) (n 7) )|for a total of 4",
                run("""
                (deftemplate st (multislot items) (slot n))
                (defrule p (st (n 1) (items $?i))
                  => (bind ?k 7)
                     (assert (st (items x $?i ?k y) (n ?k)))
                     (assert (st (items x ?k y) (n ?k))))
                (assert (st (n 1) (items a)))
                (fire)
                (facts)
                """)
                        .replace("f-1 (_initialFact)|f-2 (st (items a) (n 1) )|", ""));
    }

    // ---- 2.8: a predicate join retracts what it passed on, not what the predicate says now

    @Test
    public void predicateJoinRetractsFromItsMemory() {
        assertEquals(
                "r 1 50",
                run(
                        """
                        (defglobal ?*lim* = 10)
                        (deftemplate a (slot v))
                        (deftemplate b (slot v))
                        (defrule r (a (v ?x)) (b (v ?y&:(> ?y (+ ?x ?*lim*))))
                          => (printout t "r " ?x " " ?y crlf))
                        (assert (a (v 1)))
                        (bind ?b (assert (b (v 20))))
                        (bind ?*lim* 100)
                        (retract ?b)
                        (fire)
                        (bind ?*lim* 10)
                        (bind ?c (assert (b (v 50))))
                        (bind ?*lim* 100)
                        (printout t "" crlf)
                        (fire)
                        """));
    }

    // ---- 2.9: smaller node defects

    /** Loads CLIPS text into an engine, returning what it printed. */
    private static String load(Rete engine, String clips) {
        StringWriter out = new StringWriter();
        engine.addPrintWriter("load", out);
        try {
            engine.loadRuleset(new ByteArrayInputStream(clips.getBytes(StandardCharsets.UTF_8)));
        } finally {
            engine.removePrintWriter("load");
        }
        return out.toString().strip().replace(System.lineSeparator(), "|");
    }

    @Test
    public void temporalJoinRetractsAfterAPurge() throws Exception {
        for (String declare :
                new String[] {"(relative-time 1)", "(relative-time 1) (interval-time 0)"}) {
            Rete engine = new Rete();
            try {
                assertEquals(
                        "100 r: f-3,f-2|for a total of 1",
                        load(
                                engine,
                                "(deftemplate a (slot k) (slot n))\n"
                                        + "(deftemplate b (slot k))\n"
                                        + "(defrule r (a (k ?k) (n ?n))"
                                        + " (temporal (declare ?t "
                                        + declare
                                        + ") (b (k ?k))) => (printout t \"r \" ?n crlf))\n"
                                        + "(assert (b (k 1)))\n"
                                        + "(assert (a (k 1) (n 1)))\n"
                                        + "(agenda)\n"));
                Thread.sleep(1300);
                // a2 finds b out of its window and drops it; retracting a1 still takes back
                // the (a1, b) activation
                assertEquals(
                        "for a total of 0",
                        load(engine, "(assert (a (k 1) (n 2)))\n(retract 3)\n(agenda)\n"));
            } finally {
                engine.close();
            }
        }
    }

    @Test
    public void alphaMemoryCountsTheFactsItHolds() {
        Rete engine = new Rete();
        try {
            load(engine, "(deftemplate a (slot x))\n(assert (a (x 1)))\n(assert (a (x 2)))\n");
            org.morendo.rete.Fact f1 = engine.getFactById(2);
            org.morendo.rete.Fact f2 = engine.getFactById(3);
            org.morendo.rete.HashedAlphaMemoryImpl mem =
                    new org.morendo.rete.HashedAlphaMemoryImpl("m", engine);
            org.morendo.rete.EqHashIndex key = new org.morendo.rete.EqHashIndex(new Object[] {"k"});
            mem.addPartialMatch(key, f1, engine);
            mem.addPartialMatch(key, f1, engine);
            mem.removePartialMatch(key, f2);
            mem.addPartialMatch(key, f2, engine);
            assertEquals(2, mem.iterateAll().length);
            mem.clear();
            assertEquals(0, mem.iterateAll().length);
        } finally {
            engine.close();
        }
    }

    @Test
    public void nodeDefectsInRules() {
        assertEquals(
                "big|ta fired valid|same",
                run(
                        """
                        (deftemplate big (slot n))
                        (defrule b (big (n 1000000000000000000)) => (printout t "big" crlf))
                        (assert (big (n (* 1000000000 1000000000))))
                        (fire)
                        (deftemplate evt (multislot m))
                        (defrule ta (declare (temporal-activation TRUE)) (evt (m x $?r))
                          => (printout t "ta fired " (nth$ 1 ?r) crlf))
                        (assert-temporal (evt (effective-time 0) (expiration-time 1) (m x old)))
                        (assert-temporal
                          (evt (effective-time 0) (expiration-time 4102444800000) (m x valid)))
                        (fire)
                        (deftemplate r (slot ref))
                        (deftemplate m (multislot items))
                        (defrule mk ?f <- (m (items a $?)) => (assert (r (ref ?f))))
                        (defrule y ?f <- (m (items a $?)) (r (ref ?g&:(eq ?f ?g ?f)))
                          => (printout t "same" crlf))
                        (assert (m (items a b)))
                        (fire)
                        """));
    }

    // ---- 3.5: a fact held by value is retracted only while it is in working memory

    @Test
    public void staleFactIsNotRetractedAgain() {
        assertEquals(
                "TRUE|FALSE|f-1 (_initialFact)|f-3 (a (x 1) )|for a total of 2"
                        + "|100 grab: f-3|for a total of 1|FALSE",
                run(
                        """
                        (deftemplate a (slot x))
                        (defglobal ?*f* = nil)
                        (deffunction kill (?x) (retract ?x))
                        (defrule grab ?f <- (a (x 1)) => (bind ?*f* ?f))
                        (assert (a (x 1)))
                        (fire)
                        (printout t (kill ?*f*) crlf)
                        (assert (a (x 1)))
                        (printout t (kill ?*f*) crlf)
                        (facts)
                        (agenda)
                        (printout t (retract 99) crlf)
                        """));
    }

    // ---- 3.7: modify and duplicate with an unknown slot

    @Test
    public void modifyAndDuplicateRejectUnknownSlots() {
        String tmpl = "(deftemplate p (slot a) (slot b))\n(assert (p (a 1) (b 2)))\n";
        IllegalArgumentException e =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                run(
                                        tmpl
                                                + "(defrule m ?f <- (p (a 1)) => (modify ?f (zz"
                                                + " 9)))\n"
                                                + "(fire)"));
        assertEquals("modify: template p has no slot named zz", e.getMessage());
        e =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                run(
                                        tmpl
                                                + "(defrule d ?f <- (p (a 1)) => (duplicate ?f (zz"
                                                + " 9)))\n"
                                                + "(fire)"));
        assertEquals("duplicate: template p has no slot named zz", e.getMessage());
    }

    // ---- 3.8: a multislot modify to one value, and to no value

    @Test
    public void multislotModifyToOneValueAndToNone() {
        assertEquals(
                "touch|f-1 (_initialFact)|f-2 (m (items a) (n 4) )|f-3 (m (items) (n 4) )"
                        + "|f-4 (m (items w) (n 4) )|f-5 (m (items) (n 9) )|for a total of 5",
                run(
                        """
                        (deftemplate m (multislot items) (slot n (default 4)))
                        (defrule touch ?f <- (m (items a))
                          => (printout t "touch" crlf) (modify ?f (items a)))
                        (assert (m (items a)))
                        (fire)
                        (defrule empty ?g <- (m (items x y) (n 4)) => (modify ?g (items)))
                        (defrule dup ?g <- (m (items w)) => (duplicate ?g (items) (n 9)))
                        (assert (m (items x y) (n)))
                        (assert (m (items w)))
                        (fire)
                        (facts)
                        """));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        run(
                                """
                                (deftemplate m (multislot items) (slot n))
                                (defrule bad ?g <- (m (items z)) => (modify ?g (n)))
                                (assert (m (items z)))
                                (fire)
                                """));
    }

    // ---- 3.9: a call that gives no value in a slot

    @Test
    public void callWithoutAValueInASlot() {
        assertEquals(
                "f-1 (_initialFact)|f-2 (p (x FALSE) (m FALSE) (s \"\") )"
                        + "|f-4 (p (x 7) (m) (s \"xyz\") )|for a total of 3",
                run(
                        """
                        (deftemplate p (slot x) (multislot m) (slot s (type STRING)))
                        (deffunction nothing () (if FALSE then 1))
                        (defrule r ?f <- (p (x 5))
                          => (modify ?f (x (if FALSE then 1)) (m (nothing))))
                        (defrule q (p (x 6)) => (bind ?w xyz) (assert (p (x 7) (s ?w))))
                        (assert (p (x 5)))
                        (fire)
                        (assert (p (x 6)))
                        (fire)
                        (retract 3)
                        (facts)
                        """));
    }

    // ---- 3.10: deffacts and modules

    @Test
    public void deffactsBelongToTheirModule() {
        assertEquals(
                "f-1 (_initialFact)|f-2 (item (b 1) )|for a total of 2",
                run(
                        """
                        (deftemplate item (slot a))
                        (defmodule B)
                        (deftemplate item (slot b))
                        (deffacts stock (item (b 1)))
                        (set-focus MAIN)
                        (reset)
                        (facts)
                        """));
        assertEquals(
                "d1|d3|M2::d2|for a total of 3|(deffacts M2::d2|  (q (b 1)))|FALSE|TRUE"
                        + "|f-1 (_initialFact)|f-2 (p (a 3) )|f-3 (q (b 1) )|for a total of 3",
                run(
                        """
                        (deftemplate p (slot a))
                        (deffacts d1 (p (a 1)) (p (a 2)))
                        (defmodule M2)
                        (deftemplate M2::q (slot b))
                        (deffacts M2::d2 (q (b 1)))
                        (deffacts MAIN::d3 (p (a 3)))
                        (list-deffacts)
                        (ppdeffacts d2)
                        (printout t (undeffacts d1) crlf)
                        (printout t (undeffacts MAIN::d1) crlf)
                        (reset)
                        (facts)
                        """));
        // a deffacts that fails at reset does not stop the others
        assertEquals(
                "slot i of template t takes INTEGER, not abc|f-1 (_initialFact)|f-2 (p (a 3) )"
                        + "|for a total of 2",
                run(
                        """
                        (deftemplate t (slot i (type INTEGER)))
                        (deftemplate p (slot a))
                        (deffacts bad (t (i abc)))
                        (deffacts good (p (a 3)))
                        (reset)
                        (facts)
                        """));
    }

    // ---- 3.11: clear removes defglobals and deffunctions; reset evaluates defglobals again

    @Test
    public void clearAndResetGlobals() {
        assertEquals(
                "gen1 gen2|7 7",
                run(
                        """
                        (defglobal ?*n* = (gensym*))
                        (bind ?a ?*n*)
                        (reset)
                        (printout t ?a " " ?*n* crlf)
                        (defglobal ?*b* = 3)
                        (defglobal ?*c* = ?*b*)
                        (bind ?*b* 7)
                        (defglobal ?*b* = 7)
                        (reset)
                        (printout t ?*b* " " ?*c* crlf)
                        """));
        // clear removes the deffunction: calling it is an error (9.1: an unknown function at
        // the top level, as eval runs it, is one)
        assertThrows(
                RuntimeException.class,
                () -> run("(deffunction f () 1)\n(clear)\n(printout t (eval \"(f)\") crlf)"));
        assertThrows(
                RuntimeException.class,
                () -> run("(defglobal ?*x* = 5)\n(clear)\n(printout t (+ ?*x* 1) crlf)"));
    }

    // ---- 3.12: smaller engine defects

    @Test
    public void smallerEngineDefects() {
        assertEquals(
                "==> f-2 (t (x 1) )|==> f-3 (t (x 2) )|big|fired 3",
                run(
                        """
                        (deftemplate t (slot x))
                        (watch facts)
                        (profile assert-fact)
                        (assert (t (x 1)))
                        (unprofile all)
                        (unwatch facts)
                        (watch facts)
                        (assert (t (x 2)))
                        (unwatch facts)
                        (deftemplate n (slot v))
                        (defrule big (n (v ?v&:(> ?v 9007199254740992))) => (printout t "big" crlf))
                        (assert (n (v 9007199254740993)))
                        (assert (n (v 9007199254740992)))
                        (deftemplate c (slot k))
                        (defrule c1 (c (k ?k)) => (printout t "" ))
                        (assert (c (k 1)))
                        (assert (c (k 2)))
                        (bind ?n (fire -1))
                        (printout t "fired " ?n crlf)
                        """));
    }

    /** A bean whose equals and hashCode go by its value. */
    public static class ValueBean {
        private final int v;

        public ValueBean(int v) {
            this.v = v;
        }

        public int getV() {
            return this.v;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof ValueBean b && b.v == this.v;
        }

        @Override
        public int hashCode() {
            return this.v;
        }
    }

    @Test
    public void equalBeansAreTwoFacts() throws Exception {
        Rete engine = new Rete();
        try {
            engine.declareObject(ValueBean.class, "vb");
            engine.assertObject(new ValueBean(1), null, false, false);
            engine.assertObject(new ValueBean(1), null, false, false);
            assertEquals(
                    "1|1|2",
                    load(
                            engine,
                            "(defrule one (vb (v ?v)) => (printout t ?v crlf))\n"
                                    + "(printout t (fire) crlf)\n"));
        } finally {
            engine.close();
        }
    }

    // ---- 4.3: floats keep no scale of their own and print as in CLIPS

    @Test
    public void floatsPrintAsInClips() {
        assertEquals(
                "6.0 1.0 2.5 2.5 1500.0 FALSE 10000000.0 TRUE 1e+20 2e+300|1.02.51000.0"
                        + "|1e-05 0.0001 -2.5e-07 3.0 1000.0 3 5.0",
                run(
                        """
                        (printout t (* 2.0 3.0) " " (* 1.0 1.0 1.0) " " (+ 1.25 1.25) " " 2.50
                          " " 1.5e3 " " (integerp 1.5e3) " " (** 10 7) " " (floatp (** 10 7))
                          " " 1e20 " " (+ 1e300 1e300) crlf)
                        (printout t (str-cat 1.0 2.50 1e3) crlf)
                        (printout t 0.00001 " " 0.0001 " " -2.5e-7 " " (float 3) " "
                          (string-to-field "1e3") " " (+ 1 2) " " (- 5.5 0.5) crlf)
                        """));
        assertEquals(
                "f-1 (_initialFact)|f-2 (f (v 1500.0) )|f-3 (f (v 6.0) )|for a total of 3",
                run(
                        """
                        (deftemplate f (slot v))
                        (assert (f (v 1.5e3)))
                        (assert (f (v (* 2.0 3.0))))
                        (facts)
                        """));
    }

    // ---- 4.4: printout of a list

    @Test
    public void printoutOfAList() {
        assertEquals(
                "[(a \"b c\" 3)]|(a nil b)|()|(<Fact-2> 2.5)",
                run(
                        """
                        (printout t "[" (create$ a "b c" 3) "]" crlf)
                        (bind ?l (create$ a nil b))
                        (printout t ?l crlf (create$) crlf)
                        (deftemplate t (slot x))
                        (bind ?f (assert (t (x 1))))
                        (defrule r ?g <- (t) => (printout t (create$ ?g 2.50) crlf))
                        (fire)
                        """));
    }

    /** A bean with a primitive array property. */
    public static class ArrayBean {
        public int[] getXs() {
            return new int[] {1, 2};
        }
    }

    @Test
    public void printoutOfAPrimitiveArray() throws Exception {
        Rete engine = new Rete();
        try {
            engine.declareObject(ArrayBean.class, "ab");
            engine.assertObject(new ArrayBean(), null, false, false);
            assertEquals(
                    "(1 2)|(1 2)",
                    load(
                            engine,
                            "(defrule p (ab (xs $?x)) ?o <- (ab) => (printout t ?x crlf"
                                    + " (fact-slot-value ?o xs) crlf))\n(fire)\n"));
        } finally {
            engine.close();
        }
    }

    // ---- 4.5: the literal nil is the symbol nil, and null to Java

    @Test
    public void nilIsASymbol() {
        assertEquals(
                "[nil]|NIL anilb yes TRUE TRUE|(a nil)",
                run(
                        """
                        (bind ?x nil)
                        (printout t "[" ?x "]" crlf)
                        (printout t (upcase nil) " " (str-cat "a" nil "b") " "
                          (if nil then yes else no) " " (symbolp nil) " " (eq ?x nil) crlf)
                        (printout t (create$ a nil) crlf)
                        """));
        // the property is Java null, not the string "nil"
        assertEquals(
                "woolfel.examples.model.Account|FALSE nil",
                run(
                        """
                        (defclass woolfel.examples.model.Account)
                        (bind ?a (new woolfel.examples.model.Account))
                        (set-member ?a status "open")
                        (definstance ?a woolfel.examples.model.Account)
                        (defrule c ?f <- (woolfel.examples.model.Account (status "open"))
                          => (modify ?f (status nil)))
                        (fire)
                        (printout t (stringp (get-member ?a status)) " " (get-member ?a status) crlf)
                        """));
    }

    // ---- 4.6: functions that return names give symbols

    @Test
    public void nameFunctionsReturnSymbols() {
        assertEquals(
                "TRUE TRUE TRUE TRUE TRUE TRUE TRUE",
                run(
                        """
                        (deftemplate t (slot x))
                        (bind ?id (assert (t (x 1))))
                        (printout t (eq (get-current-module) MAIN) " " (eq (get-strategy) depth)
                          " " (symbolp (get-strategy)) " " (symbolp (set-strategy depth))
                          " " (eq (fact-relation ?id) t) " " (eq (focus) MAIN)
                          " " (symbolp (set-focus MAIN)) crlf)
                        """));
    }

    // ---- 4.7: booleans print as TRUE and FALSE in str-cat, sym-cat and format

    @Test
    public void booleansPrintUpperCase() {
        assertEquals(
                "TRUEFALSE|TRUE|FALSE-1.5|(a b)",
                run(
                        """
                        (printout t (str-cat (eq 1 1) FALSE) crlf)
                        (printout t (format nil "%s" TRUE) crlf)
                        (printout t (sym-cat (eq 1 2) "-" 1.50) crlf)
                        (printout t (str-cat (create$ a b)) crlf)
                        """));
    }

    // ---- 4.8: only FALSE is false, in if and while alike; eq compares text exactly

    @Test
    public void onlyFalseIsFalse() {
        assertEquals(
                "yes 3 3 yes no no|FALSE FALSE TRUE TRUE",
                run(
                        """
                        (bind ?a 0)
                        (while "" do (bind ?a (+ ?a 1)) (if (> ?a 2) then (break)))
                        (bind ?b 0)
                        (while (create$ a) (bind ?b (+ ?b 1)) (if (> ?b 2) then (break)))
                        (printout t (if "FALSE" then yes else no) " " ?a " " ?b " "
                          (if nil then yes else no) " " (if (sym-cat FALSE) then yes else no)
                          " " (if FALSE then yes else no) crlf)
                        (printout t (eq "true" "TRUE") " " (eq True TRUE) " " (eq TRUE true)
                          " " (eq (sym-cat TRUE) TRUE) crlf)
                        """));
    }

    // ---- 4.9: a call that gives no value, as an argument

    @Test
    public void callWithNoValueAsArgument() {
        assertEquals(
                "[hi|]|[]|hi|ab",
                run(
                        """
                        (deffunction hi () (printout t "hi" crlf))
                        (printout t "[" (hi) "]" crlf)
                        (printout t "[" (eval "") "]" crlf)
                        (printout t (str-cat "a" (hi) "b") crlf)
                        """));
        assertThrows(
                RuntimeException.class,
                () -> run("(deffunction hi () (printout t \"\"))\n(printout t (+ 1 (hi)))"));
    }

    // ---- 4.10: list functions

    @Test
    public void listFunctions() {
        assertEquals(
                "TRUE TRUE TRUE TRUE|1 (abc)|(nil a b) (a b c)|TRUE TRUE FALSE|FALSE 2 (a b)",
                run(
                        """
                        (bind ?l (create$ a b))
                        (printout t (set-contains (create-set$ a b) a) " "
                          (map-contains (tokenize "x y") x) " "
                          (set-contains (create-set$ "Apple") "Apple") " "
                          (subsetp (create$ a) ?l) crlf)
                        (printout t (length$ (first$ (create$ abc def))) " "
                          (first$ (create$ abc def)) crlf)
                        (printout t (insert$ ?l 1 nil) " " (insert$ ?l 3 c) crlf)
                        (printout t (any-eq 1 1.0) " " (any-eq 6.0 (* 2.0 3.0)) " "
                          (any-eq nil a) crlf)
                        (printout t (member$ "a" (create$ a)) " " (member$ a (create$ b a)) " "
                          (delete-member$ (create$ a "a" b) "a") crlf)
                        """));
        assertThrows(RuntimeException.class, () -> run("(insert$ (create$ a b) 0 x)"));
        assertThrows(RuntimeException.class, () -> run("(insert$ (create$ a b) 4 x)"));
        assertThrows(RuntimeException.class, () -> run("(replace$ (create$ a b) 0 1 x)"));
    }

    // ---- 4.11: string and text functions

    @Test
    public void stringAndTextFunctions() {
        assertEquals(
                "0.5|1e+06|1e-05|    3.14|2.5     |ff|10|0 -1|{cat=2}|{cat=1}|hello|a\tb"
                        + "|1 abc \uD83D\uDE00 2|nil",
                run(
                        """
                        (printout t (format nil "%g|%g|%g|%8.3g|%-8g|%x|%o" 0.5 1000000 0.00001
                          3.14159 2.5 255 8) crlf)
                        (printout t (str-compare "abcX" "abcY" 3) " " (str-compare "abcX" "abcY")
                          crlf)
                        (printout t (tokenize "cat. cat") crlf (stop-word "the cat" (create$ the))
                          crlf)
                        (printout t (echo hello))
                        (printout t "a" tab "b" crlf)
                        (printout t (str-length "\uD83D\uDE00") " " (sub-string 1 3000000000 "abc")
                          " " (sub-string 2 2 "a\uD83D\uDE00b") " " (str-index "b" "\uD83D\uDE00b")
                          crlf)
                        (printout t (nth$ 3000000000 (create$ a b)) crlf)
                        """));
        assertThrows(RuntimeException.class, () -> run("(format nil \"%s\")"));
    }

    // ---- 4.12: other functions

    @Test
    public void otherFunctions() {
        assertEquals(
                "TRUE TRUE TRUE|(a b) (a b)|TRUE FALSE",
                run(
                        """
                        (printout t (is-nil nil) " " (>= 5) " " (<= 5) crlf)
                        (bind $?x (create$ a b))
                        (printout t ?x " " $?x crlf)
                        (printout t (evenp 4) " " (build "(+ 1 2)") crlf)
                        """));
        assertEquals(
                "f-3 (t (x 2) )|for a total of 1|f-4 (t (x 3) )|f-5 (t (x 4) )|for a total of 2"
                        + "|f-1 (_initialFact)|f-5 (t (x 4) )|for a total of 2",
                run(
                        """
                        (deftemplate t (slot x))
                        (assert (t (x 1)))
                        (assert (t (x 2)))
                        (assert (t (x 3)))
                        (assert (t (x 4)))
                        (facts 3 3)
                        (facts 4)
                        (retract 2 3)
                        (bind ?f 4)
                        (retract ?f)
                        (facts)
                        """));
        assertEquals(
                "(deftemplate p|   (slot a (type INTEGER) (default 3))|   (multislot b))",
                run(
                        """
                        (defmodule M)
                        (deftemplate p (slot a (type INTEGER) (default 3)) (multislot b))
                        (focus MAIN)
                        (ppdeftemplate p)
                        """));
        String rule =
                """
                (deftemplate p (slot a) (slot b))
                (deftemplate q (slot a))
                (defrule r (p (a ?x) (b ?y&:(> ?y 2))) (q (a ?x)) (not (q (a 99)))
                  => (printout t "r" crlf))
                """;
        // a slot predicate's alpha node was cast to a join
        run(rule + "(matches r)\n(right-matches r)\n");
        // no fact for the negated pattern
        assertEquals(
                "(p (a 1) (b 3) )|(q (a 1) )|r 27",
                run(rule + "(generate-facts r)\n(topology-cost r)\n"));
        assertEquals(
                "2026-01-01T00:01:30Z",
                run("(printout t (add-minutes 1.5 \"2026-01-01T00:00:00Z\") crlf)"));
        assertThrows(RuntimeException.class, () -> run("(add-hours 1 \"garbage\")"));
    }

    // ---- 5.3: use-macro without the macro classes keeps reflection

    @Test
    public void useMacroWithoutClasses() {
        assertEquals(
                "woolfel.examples.model.Address|f-2 (woolfel.examples.model.Address (accountId nil)"
                        + " (city nil) (state nil) (street1 nil) (street2 nil) (zip nil) )",
                run("""
                (defclass woolfel.examples.model.Address)
                (use-macro woolfel.examples.model.Address)
                (bind ?a (new woolfel.examples.model.Address))
                (definstance ?a woolfel.examples.model.Address)
                (facts woolfel.examples.model.Address)
                """)
                        .replace("|for a total of 1", ""));
    }

    // ---- 5.4: definstance of an undeclared class is an error

    @Test
    public void definstanceOfUndeclaredClass() {
        assertThrows(
                RuntimeException.class,
                () ->
                        run(
                                """
                                (bind ?h (new woolfel.examples.model.Hobby))
                                (definstance ?h)
                                """));
    }

    // ---- 5.5: load-package imports a package or a class

    @Test
    public void loadPackageImports() {
        assertEquals(
                "TRUE 1.5",
                run(
                        """
                        (load-package java.util)
                        (load-package "java.math.*")
                        (bind ?l (new ArrayList))
                        (printout t (instanceof ?l ArrayList) " " (new BigDecimal "1.5") crlf)
                        """));
    }

    // ---- 5.6: the engine stops listening to beans on clear and close

    /** An account that tells how many listeners it has. */
    public static class CountedAccount extends woolfel.examples.model.Account {
        int listenerCount() {
            return this.listeners.size();
        }
    }

    @Test
    public void engineStopsListeningOnClearAndClose() throws Exception {
        CountedAccount account = new CountedAccount();
        Rete engine = new Rete();
        try {
            engine.declareObject(CountedAccount.class, "acct");
            engine.assertObject(account, null, false, true);
            assertEquals(1, account.listenerCount());
            load(engine, "(clear)\n");
            assertEquals(0, account.listenerCount());
            engine.declareObject(CountedAccount.class, "acct");
            engine.assertObject(account, null, false, true);
            assertEquals(1, account.listenerCount());
        } finally {
            engine.close();
        }
        assertEquals(0, account.listenerCount());
    }

    // ---- 6.6: query definition and parameters

    @Test
    public void queryParameters() {
        String q8 =
                """
                (deftemplate n (slot k) (slot v))
                (assert (n (k a) (v 5)))
                (assert (n (k a) (v 20)))
                (defquery q8 (declare (variables ?lim)) (n (k ?k) (v ?v)) (test (> ?v ?lim)))
                """;
        assertEquals(
                "1 2",
                run(
                        q8
                                + "(printout t (length$ (run-query q8 10)) \" \" (length$"
                                + " (run-query q8 1)) crlf)"));
        assertThrows(RuntimeException.class, () -> run(q8 + "(run-query q8)"));
        assertThrows(RuntimeException.class, () -> run(q8 + "(run-query q8 1 2)"));
    }

    // ---- 6.7: graph queries run their not joins and take literal predicates

    @Test
    public void graphQueries() {
        assertEquals(
                "1 1 0|1",
                run(
                        """
                        (deftemplate x (slot n))
                        (defgraphquery leaves (declare (variables ?t))
                          (Node (nodeType ?t) (id ?i)) (not (Edge (source ?i))))
                        (defgraphquery heavy (declare (variables ?t))
                          (Node (nodeType ?t) (weight ?w&:(> ?w 1))))
                        (bind ?g (load-graph ./samples/graphquery/graphdata.clp))
                        (bind ?r1 (length$ (run-graph-query ?g leaves "noun")))
                        (bind ?a (assert (x (n 1))))
                        (bind ?r2 (length$ (run-graph-query ?g leaves "noun")))
                        (bind ?r3 (length$ (run-graph-query ?g heavy "noun")))
                        (bind ?b (assert (x (n 2))))
                        (printout t ?r1 " " ?r2 " " ?r3 crlf (- ?b ?a) crlf)
                        """));
    }

    // ---- 6.9: within-* holds in either order

    @Test
    public void withinEitherOrder() {
        assertEquals(
                "TRUE TRUE FALSE TRUE",
                run(
                        """
                        (bind ?t (now))
                        (printout t (within-minutes 4 (add-minutes 2 ?t) ?t) " "
                          (within-minutes 4 ?t (add-minutes 2 ?t)) " "
                          (within-hours 1 (add-hours 2 ?t) ?t) " "
                          (within-days 1 (add-hours 20 ?t) ?t) crlf)
                        """));
    }

    // ---- 6.10: cubes and temporal, smaller

    static final String SALES =
            """
            (deftemplate sale (slot region) (slot amount))
            (deftemplate ask (slot region) (slot min))
            (defcube S <- (sale (region ?r) (amount ?a)) (dimension Region ?r) (dimension Amt ?a)
              (Total (sum ?a)))
            (assert (sale (region east) (amount 10)))
            (assert (sale (region east) (amount 5)))
            (assert (sale (region west) (amount 7)))
            """;

    @Test
    public void cubequeryInADefquery() {
        assertEquals(
                "S|2 2",
                run(
                        SALES
                                + """
                                (assert (ask (region east)))
                                (assert (ask (region west)))
                                (defquery cq (declare (variables ?x))
                                  (ask (region ?r)) (cubequery (S (Region ?r) (Total ?t))))
                                (printout t (length$ (run-query cq 1)) " "
                                  (length$ (run-query cq 1)) crlf)
                                """));
    }

    @Test
    public void cubequeryCachesByThreshold() {
        assertEquals(
                "S|r east 6 10|r east 4 15|all 6 17|all 4 22",
                run(
                        SALES
                                + """
                                (defrule r (ask (region ?r) (min ?m))
                                  (cubequery (S (Region ?r) (Amt ?a&:(> ?a ?m)) (Total ?t)))
                                  => (printout t "r " ?r " " ?m " " ?t crlf))
                                (assert (ask (region east) (min 4)))
                                (assert (ask (region east) (min 6)))
                                (fire)
                                (defrule all (ask (region ?r) (min ?m))
                                  (cubequery (S (Amt ?a&:(> ?a ?m)) (Total ?t)))
                                  => (printout t "all " ?m " " ?t crlf))
                                (fire)
                                """));
    }

    @Test
    public void cubeMeasuresAreExact() {
        assertEquals(
                "C|b 55 5.5 9 8 7 2.872281323269014 10|a 0.3 0.15 0.2 0.2 0.2 0.05 0.2",
                run(
                        """
                        (deftemplate v (slot g) (slot x))
                        (deftemplate ask (slot g))
                        (defcube C <- (v (g ?g) (x ?x)) (dimension G ?g) (Total (sum ?x))
                          (Avg (average ?x)) (P90 (90-percentile ?x)) (P80 (80-percentile ?x))
                          (P70 (70-percentile ?x)) (Sd (stdev ?x)) (Mx (max ?x)))
                        (assert (v (g a) (x 0.1)))
                        (assert (v (g a) (x 0.2)))
                        (loop-for-count (?i 1 10) (assert (v (g b) (x ?i))))
                        (defrule r (ask (g ?g))
                          (cubequery (C (G ?g) (Total ?t) (Avg ?a) (P90 ?p) (P80 ?p8) (P70 ?p7)
                            (Sd ?s) (Mx ?m)))
                          => (printout t ?g " " ?t " " ?a " " ?p " " ?p8 " " ?p7 " " ?s " " ?m crlf))
                        (assert (ask (g a)))
                        (assert (ask (g b)))
                        (fire)
                        """));
    }

    @Test
    public void leadingTemporalElementHasAWindow() throws Exception {
        Rete engine = new Rete();
        try {
            load(
                    engine,
                    """
                    (deftemplate e (slot n))
                    (deftemplate k (slot n))
                    (assert (e (n 1)))
                    """);
            Thread.sleep(1200);
            assertEquals(
                    "r2 2|r 2",
                    load(
                            engine,
                            """
                            (defrule r (temporal (declare ?t (relative-time 1)) (e (n ?n)))
                              => (printout t "r " ?n crlf))
                            (defrule r2 (temporal (declare ?t (relative-time 1)) (e (n ?n)))
                              (k (n ?n)) => (printout t "r2 " ?n crlf))
                            (assert (e (n 2)))
                            (assert (k (n 2)))
                            (assert (k (n 1)))
                            (fire)
                            """));
        } finally {
            engine.close();
        }
    }

    // ---- 7.2: routers

    @Test
    public void routers() throws Exception {
        java.nio.file.Path first = java.nio.file.Files.createTempFile("morendo-r1", ".txt");
        java.nio.file.Path second = java.nio.file.Files.createTempFile("morendo-r2", ".txt");
        try {
            assertEquals(
                    "TRUE FALSE",
                    run("(bind ?a (open \""
                                    + first.toString().replace("\\", "/")
                                    + "\" f \"w\"))\n"
                                    + "(bind ?b (open \""
                                    + second.toString().replace("\\", "/")
                                    + "\" f \"w\"))\n"
                                    + "(printout f \"first\" crlf)\n(close f)\n"
                                    + "(printout t ?a \" \" ?b crlf)")
                            .replaceAll("^open: [^|]*\\|", ""));
            assertEquals("first", java.nio.file.Files.readString(first).strip());
            assertEquals("", java.nio.file.Files.readString(second));
        } finally {
            java.nio.file.Files.deleteIfExists(first);
            java.nio.file.Files.deleteIfExists(second);
        }
        assertThrows(RuntimeException.class, () -> run("(readline h)"));
        assertThrows(RuntimeException.class, () -> run("(read h)"));
        // no command waits: nil at once (it waited for ever)
        assertEquals("nil", run("(printout t (read-command) crlf)"));
        Rete engine = new Rete();
        try {
            org.morendo.messagerouter.StringChannel channel =
                    engine.getMessageRouter().openChannel("bugs02");
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                    java.time.Duration.ofSeconds(30),
                    () -> channel.executeCommand("(bind ?c (read-command))", true));
        } finally {
            engine.close();
        }
    }

    // ---- 7.3: save-facts and load-facts

    @Test
    public void saveAndLoadFacts() throws Exception {
        java.nio.file.Path file = java.nio.file.Files.createTempFile("morendo-facts", ".clp");
        String path = file.toString().replace("\\", "/");
        String template = "(deftemplate a (slot x) (slot d (type DATE)) (multislot m) (slot s))\n";
        try {
            run(
                    template
                            + "(assert (a (x 1) (d \"2026-12-03T16:33:10Z\") (m p \"q r\" 2.5)"
                            + " (s \"he said \\\"hi\\\"\")))\n"
                            + "(save-facts \""
                            + path
                            + "\")\n");
            assertEquals(
                    "(a (x 1) (d \"2026-12-03T16:33:10Z\") (m p \"q r\" 2.5) (s \"he said"
                            + " \\\"hi\\\"\"))",
                    java.nio.file.Files.readString(file).strip());
            assertEquals(
                    "TRUE|FALSE 3 he said \"hi\"",
                    run(
                            template
                                    + "(defmodule B)\n(printout t (load-facts \""
                                    + path
                                    + "\") crlf)\n"
                                    + "(defrule MAIN::r (a (d ?d) (m $?m) (s ?s)) => (printout t"
                                    + " (stringp ?d) \" \" (length$ ?m) \" \" ?s crlf))\n"
                                    + "(focus MAIN)\n(fire)\n"));
        } finally {
            java.nio.file.Files.deleteIfExists(file);
        }
    }

    // ---- 7.4: a stream channel runs its input in order and stops at its end

    @Test
    public void streamChannelStopsAtTheEnd() throws Exception {
        Rete engine = new Rete();
        try {
            String text =
                    """
                    (deffunction f (?x) (* ?x 2))
                    (printout t (f 3) crlf)
                    (defrule r => (printout t (f 4) crlf))
                    (fire)
                    """;
            org.morendo.messagerouter.StreamChannel channel =
                    engine.getMessageRouter()
                            .openChannel(
                                    "bugs02-stream",
                                    new ByteArrayInputStream(
                                            text.getBytes(StandardCharsets.UTF_8)));
            StringBuilder out = new StringBuilder();
            int results = 0;
            long deadline = System.currentTimeMillis() + 30_000;
            while (results < 4 && System.currentTimeMillis() < deadline) {
                java.util.List<org.morendo.messagerouter.MessageEvent> events =
                        new java.util.ArrayList<>();
                channel.fillEventList(events);
                for (org.morendo.messagerouter.MessageEvent event : events) {
                    switch (event.getType()) {
                        case ENGINE -> out.append(event.getMessage());
                        case RESULT, ERROR -> results++;
                        default -> {}
                    }
                }
                Thread.sleep(10);
            }
            assertEquals("6|8", out.toString().strip().replace(System.lineSeparator(), "|"));
            // the channel's thread ends with its input (it spun at full CPU)
            boolean ended = false;
            while (!ended && System.currentTimeMillis() < deadline) {
                ended =
                        Thread.getAllStackTraces().keySet().stream()
                                .noneMatch(t -> t.getName().equals("morendo-stream-channel"));
                Thread.sleep(10);
            }
            org.junit.jupiter.api.Assertions.assertTrue(ended, "the stream thread ended");
        } finally {
            engine.close();
        }
    }

    // ---- 7.5: channels opened at once get distinct ids

    @Test
    public void channelIdsAreDistinct() throws Exception {
        Rete engine = new Rete();
        try {
            org.morendo.messagerouter.MessageRouter router = engine.getMessageRouter();
            java.util.Set<String> ids = java.util.concurrent.ConcurrentHashMap.newKeySet();
            java.util.List<Thread> threads = new java.util.ArrayList<>();
            for (int t = 0; t < 8; t++) {
                threads.add(
                        Thread.ofPlatform()
                                .start(
                                        () -> {
                                            for (int i = 0; i < 500; i++) {
                                                ids.add(router.openChannel("c").getChannelId());
                                            }
                                        }));
            }
            for (Thread thread : threads) {
                thread.join();
            }
            assertEquals(4000, ids.size());
        } finally {
            engine.close();
        }
    }

    // ---- 1.23: the operator words + - * / are symbols where a value is expected

    @Test
    public void operatorWordsAreSymbols() {
        assertEquals(
                "(+ - * /)|a-b|TRUE|op + (- * /)|3 2.0",
                run(
                        """
                        (printout t (create$ + - * /) crlf)
                        (printout t (sym-cat a - b) crlf)
                        (printout t (eq - -) crlf)
                        (deftemplate t (slot op) (multislot ops))
                        (assert (t (op +) (ops - * /)))
                        (defrule r (t (op +) (ops $?o)) => (printout t "op + " ?o crlf))
                        (fire)
                        (printout t (- 5 2) " " (/ 8 4) crlf)
                        """));
    }

    // ---- 1.24: a multislot takes a type and a default

    @Test
    public void multislotAttributes() {
        String template =
                """
                (deftemplate p (multislot e (default a b)) (multislot n (type INTEGER))
                  (multislot f (type FLOAT) (default 1 2)) (multislot c (default (create$ x y) z)))
                """;
        assertEquals(
                "(a b) (1 2) (1.0 2.0) (x y z)",
                run(
                        template
                                + "(defrule r (p (e $?e) (n $?n) (f $?f) (c $?c))"
                                + " => (printout t ?e \" \" ?n \" \" ?f \" \" ?c crlf))\n"
                                + "(assert (p (n 1 2)))\n(fire)\n"));
        // the type is checked on each field
        assertThrows(RuntimeException.class, () -> run(template + "(assert (p (n 1 x)))\n"));
    }

    // ---- 9.1: CLIPS 6.4 functions that were missing

    @Test
    public void focusStackFunctions() {
        assertEquals(
                "A|(A|B|MAIN)|A|B|MAIN|A|B|MAIN|FALSE|MAIN",
                run("""
                (defmodule A)
                (defmodule B)
                (set-current-module MAIN)
                (focus A B)
                (printout t (get-focus) crlf)
                (printout t (get-focus-stack) crlf)
                (list-focus-stack)
                (printout t (pop-focus) crlf)
                (printout t (set-current-module MAIN) crlf)
                (clear-focus-stack)
                (printout t (get-focus) crlf)
                (printout t (pop-focus) " " (get-focus) crlf)
                """)
                        .replace(" ", "|"));
    }

    @Test
    public void factFunctionsAndForms() {
        assertEquals(
                "(p|   (a 1)|   (e x y))|(a e)|5|f-2 (p (a 8) (e x y) )|f-3 (p (a 9) (e x y) )"
                        + "|f-4 (q (b 1) )|f-5 (q (b 2) )|f-6 (p (a 7) (e) )|1|0",
                run("""
                (deftemplate p (slot a) (multislot e))
                (deftemplate q (slot b))
                (assert (p (a 1) (e x y)))
                (ppfact 2)
                (printout t (fact-slot-names 2) crlf)
                (modify 2 (a 8))
                (duplicate 2 (a 9))
                (printout t (assert (q (b 1)) (q (b 2))) crlf)
                (assert-string "(p (a 7))")
                (facts)
                (retract *)
                (printout t (fact-count) crlf)
                (printout t (length (create$)) crlf)
                """)
                        .replaceAll("\\|for a total of \\d+", "")
                        .replace("|f-1 (_initialFact)", ""));
    }

    @Test
    public void callFunctions() {
        assertEquals(
                "abcd|3|ab|3.141592653589793|x 1|y",
                run(
                        """
                        (printout t (str-cat (expand$ (create$ a b c)) d) crlf)
                        (printout t (funcall + 1 2) crlf)
                        (printout t (funcall str-cat a b) crlf)
                        (printout t (pi) crlf)
                        (println "x " 1)
                        (print "y" crlf)
                        """));
        // an unknown function is an error at the top level too (it answered FALSE)
        assertThrows(RuntimeException.class, () -> run("(no-such-function 1)"));
    }

    @Test
    public void factSetQueries() {
        String facts =
                """
                (deftemplate p (slot a))
                (deftemplate q (slot b))
                (assert (p (a 1)) (p (a 2)) (q (b 1)) (q (b 2)) (q (b 3)))
                """;
        assertEquals(
                "TRUE FALSE|(<Fact-3>)|(<Fact-2> <Fact-4> <Fact-3> <Fact-5>)|pair 1 1|pair 2 2"
                        + "|first 2|q 4|q 5|q 6|0",
                run(
                        facts
                                + """
                                (printout t (any-factp ((?f p)) (> ?f:a 1)) " "
                                  (any-factp ((?f p)) (> ?f:a 5)) crlf)
                                (printout t (find-fact ((?f p)) (> ?f:a 1)) crlf)
                                (printout t (find-all-facts ((?f p) (?g q)) (= ?f:a ?g:b)) crlf)
                                (do-for-all-facts ((?f p) (?g q)) (= ?f:a ?g:b)
                                  (printout t "pair " ?f:a " " ?g:b crlf))
                                (do-for-fact ((?f p)) TRUE (printout t "first " (fact-index ?f) crlf))
                                (do-for-all-facts ((?f q)) TRUE
                                  (printout t "q " (fact-index ?f) crlf) (if (= ?f:b 3) then (break)))
                                (delayed-do-for-all-facts ((?f p q)) TRUE (retract ?f))
                                (printout t (length$ (find-all-facts ((?f p q)) TRUE)) crlf)
                                """));
        // in a rule's actions, with asserts of several facts
        assertEquals(
                "q 4|q 5|q 6|q 8|q 9|found 2",
                run(
                        facts
                                + """
                                (deftemplate go (slot n))
                                (defrule r (go (n ?n)) =>
                                  (assert (q (b ?n)) (q (b (+ ?n 1))))
                                  (do-for-all-facts ((?f q)) TRUE
                                    (printout t "q " (fact-index ?f) crlf))
                                  (printout t "found "
                                    (length$ (find-all-facts ((?x q)) (> ?x:b 3))) crlf))
                                (assert (go (n 5)))
                                (fire)
                                """));
    }

    // ---- 5.7: use-macro of an undeclared class

    @Test
    public void useMacroOfAnUndeclaredClass() {
        RuntimeException e =
                assertThrows(
                        RuntimeException.class,
                        () -> run("(use-macro woolfel.examples.model.Account)"));
        assertTrue(e.getMessage().contains("no class woolfel.examples.model.Account"));
    }

    // ---- 1.25: a slot's default takes a symbol, and a call

    @Test
    public void slotDefaultTakesAnyConstant() {
        assertEquals(
                "f-2 (p (s no) (n 3) (b TRUE) (m -) )|fired",
                run("""
                (deftemplate p (slot s (default no)) (slot n (default (+ 1 2)))
                  (slot b (default TRUE)) (slot m (default -)))
                (assert (p))
                (defrule r (p (s no) (n 3)) => (printout t "fired" crlf))
                (facts p)
                (fire)
                """)
                        .replaceAll("\\|for a total of \\d+", ""));
    }
}
