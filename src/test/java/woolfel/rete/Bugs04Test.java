package woolfel.rete;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.morendo.rete.RuleBase;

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
}
