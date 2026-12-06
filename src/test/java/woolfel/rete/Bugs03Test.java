package woolfel.rete;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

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
}
