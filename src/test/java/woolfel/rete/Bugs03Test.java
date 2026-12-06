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
}
