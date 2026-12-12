/*
 * Copyright 2002-2008 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://jamocha.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.morendo.gui.editor.FactEditor;
import org.morendo.messagerouter.InterestType;
import org.morendo.messagerouter.MessageEvent;
import org.morendo.messagerouter.StringChannel;
import org.morendo.rete.Fact;
import org.morendo.rete.Rete;
import org.morendo.rete.Slot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

/** The parts of the GUI that need no window (Bugs-03 7). */
public class GuiTest {

    // ---- 7.1: a row of a sorted table is not the same row of its data

    @Test
    public void aSortedTablesRowsLeadToTheirData() {
        DefaultTableModel data = new DefaultTableModel(new Object[] {"name"}, 0);
        for (String name : List.of("b", "d", "a", "c")) {
            data.addRow(new Object[] {name});
        }
        TableSorter sorter = new TableSorter(new TableMap());
        ((TableMap) sorter.getModel()).setModel(data);
        sorter.tableChanged(null);
        sorter.sortByColumn(0, false);
        List<Object> shown = new ArrayList<>();
        List<Object> selected = new ArrayList<>();
        for (int row = 0; row < 4; row++) {
            shown.add(sorter.getValueAt(row, 0));
            selected.add(data.getValueAt(sorter.modelRow(row), 0));
        }
        assertEquals(List.of("d", "c", "b", "a"), shown);
        assertEquals(shown, selected);
    }

    // ---- 7.2: the buttons that change the engine do not block the window

    @Test
    @Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void aCommandDoesNotBlockTheEventThread() throws Exception {
        Rete engine = new Rete();
        try {
            StringChannel busy = engine.getMessageRouter().openChannel("busy");
            busy.executeCommand("(deftemplate p (slot n)) (assert (p (n 1)))", true);
            assertEquals(2, engine.getAllFacts().size());
            CompletableFuture<Integer> shown = new CompletableFuture<>();
            // the engine is busy when the button is pressed
            busy.executeCommand("(bind ?i 0) (while (< ?i 300000) (bind ?i (+ ?i 1)))");
            SwingUtilities.invokeAndWait(
                    () ->
                            EngineCommands.run(
                                    engine,
                                    "(retract 2)",
                                    () -> {
                                        assertTrue(SwingUtilities.isEventDispatchThread());
                                        shown.complete(engine.getAllFacts().size());
                                    }));
            assertEquals(1, shown.get(15, TimeUnit.SECONDS));
        } finally {
            engine.close();
        }
    }

    @Test
    @Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void aBlockedCommandReturnsOnAChannelWithoutInterest() {
        Rete engine = new Rete();
        try {
            StringChannel channel =
                    engine.getMessageRouter().openChannel("none", InterestType.NONE);
            channel.executeCommand("(+ 1 1)", true);
            List<MessageEvent> events = new ArrayList<>();
            channel.fillEventList(events);
            assertEquals(MessageEvent.Type.RESULT, events.get(events.size() - 1).getType());
            // and still gets none of the events of a command nobody waits for
            channel.executeCommand("(+ 1 1)");
            engine.getMessageRouter().openChannel("other").executeCommand("(+ 1 1)", true);
            events.clear();
            channel.fillEventList(events);
            assertEquals(List.of(), events);
        } finally {
            engine.close();
        }
    }

    // ---- Bugs-03 7.8: the tabs read the engine while rules run

    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void theEngineIsReadBetweenCommands() throws Exception {
        Rete engine = new Rete();
        try {
            StringChannel busy = engine.getMessageRouter().openChannel("busy");
            busy.executeCommand(
                    "(deftemplate p (slot n)) (defrule r ?f <- (p (n ?n&:(< ?n 100))) => (assert (p"
                            + " (n (+ ?n 1)))))",
                    true);
            List<CompletableFuture<Integer>> shown = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                busy.executeCommand("(reset) (assert (p (n 0))) (fire)");
                CompletableFuture<Integer> size = new CompletableFuture<>();
                shown.add(size);
                EngineCommands.read(
                        engine,
                        e -> new ArrayList<>(e.getAllFacts()),
                        facts ->
                                size.complete(
                                        SwingUtilities.isEventDispatchThread()
                                                ? facts.size()
                                                : -1));
            }
            for (CompletableFuture<Integer> size : shown) {
                assertEquals(102, size.get(30, TimeUnit.SECONDS));
            }
            // a reader that fails does not end the command thread
            EngineCommands.read(
                    engine,
                    e -> {
                        throw new IllegalStateException("the test's own");
                    },
                    nothing -> {});
            busy.executeCommand("(+ 1 1)", true);
            assertTrue(engine.getMessageRouter().isRunning());
        } finally {
            engine.close();
        }
    }

    // ---- Bugs-03 7.9: the fact editor put every value in quotes, as it was typed

    /** The fact the editor asserts for the texts typed for the slots n, s and m. */
    private static String edited(String n, String s, String... m) {
        Rete engine = new Rete();
        try {
            StringChannel channel = engine.getMessageRouter().openChannel("test");
            channel.executeCommand(
                    "(defmodule A) (deftemplate p (slot n) (slot s (type STRING)) (multislot m))"
                            + " (defmodule B)",
                    true);
            Map<Slot, List<String>> values = new LinkedHashMap<>();
            Slot[] slots = (Slot[]) engine.findTemplate("A::p").getAllSlots();
            values.put(slots[0], List.of(n));
            values.put(slots[1], List.of(s));
            values.put(slots[2], List.of(m));
            List<String> facts = new ArrayList<>();
            for (boolean onLines : new boolean[] {false, true}) {
                channel.executeCommand("(reset)", true);
                channel.executeCommand(FactEditor.assertion("A::p", values, onLines), true);
                facts.add(engine.getAllFacts().get(1).toFactString());
            }
            assertEquals(facts.get(0), facts.get(1));
            return facts.get(0);
        } finally {
            engine.close();
        }
    }

    @Test
    public void theFactEditorAssertsWhatWasTyped() {
        assertEquals(
                "f-2 (p (n 5) (s \"5\") (m 1 -2.5 red) )", edited("5", "5", "1", "-2.5", "red"));
        assertEquals(
                "f-2 (p (n \"say \\\"hi\\\"\") (s \"a\\\\b\") (m \"x y\" TRUE) )",
                edited("say \"hi\"", "a\\b", "x y", "TRUE"));
        assertEquals(
                "f-2 (p (n \"5\") (s \"q\") (m \"(\" \"?x\") )",
                edited("\"5\"", "\"q\"", "(", "?x"));
        // a field left empty leaves the slot to its default
        assertEquals("f-2 (p (n nil) (s \"\") (m) )", edited("", " "));
    }

    // ---- Bugs-03 7.9: the console ended a line wherever its polling had stopped

    @Test
    public void theConsoleShowsTheOutputAsItWasPrinted() {
        Rete engine = new Rete();
        try {
            StringChannel channel = engine.getMessageRouter().openChannel("console");
            channel.executeCommand(
                    "(progn (printout t \"  a \") (printout t b) (printout t crlf crlf \" c\"))",
                    true);
            List<MessageEvent> events = new ArrayList<>();
            channel.fillEventList(events);
            assertTrue(events.size() > 3, events.toString());
            // however the events are cut into polls
            for (int size = 1; size <= events.size(); size++) {
                ConsoleText console = new ConsoleText();
                StringBuilder shown = new StringBuilder();
                boolean finished = false;
                for (int i = 0; i < events.size(); i += size) {
                    assertEquals(false, finished);
                    shown.append(console.of(events.subList(i, Math.min(i + size, events.size()))));
                    finished = console.takeFinished();
                }
                assertTrue(finished);
                assertEquals("  a b\n\n c\n", shown.toString().replace("\r\n", "\n"));
            }
        } finally {
            engine.close();
        }
    }

    // ---- Bugs-03 7.10: the selected cube, or object with an unset array

    public static class Tagged {
        private String[] tags;

        public String[] getTags() {
            return tags;
        }

        public void setTags(String[] tags) {
            this.tags = tags;
        }
    }

    @Test
    public void everyTemplateAndFactCanBeShown() throws Exception {
        Rete engine = new Rete();
        try {
            engine.declareObject(Tagged.class, "tagged");
            engine.assertObject(new Tagged(), "tagged", false, true);
            engine.getMessageRouter()
                    .openChannel("test")
                    .executeCommand(
                            "(deftemplate sale (slot region (type STRING)) (slot amount) (multislot"
                                    + " m)) (defcube S <- (sale (region ?r) (amount ?a)) (dimension"
                                    + " Region ?r) (Total (sum ?a))) (assert (sale (region \"a b\")"
                                    + " (amount 5) (m 1 x)))",
                            true);
            StringBuilder shown = new StringBuilder();
            for (String name : List.of("sale", "S")) {
                shown.append(SelectionText.of(name, engine.findTemplate(name)));
            }
            assertEquals(
                    """
                    (sale
                        (slot region (type STRING))
                        (slot amount)
                        (multislot m)
                    )(S
                        (slot Region)
                        (slot Total)
                        (slot dataset)
                    )\
                    """,
                    shown.toString());
            shown.setLength(0);
            for (Fact fact : engine.getAllFacts()) {
                shown.append(SelectionText.of(fact).replaceFirst("f-\\d+ ", ""));
            }
            String facts = shown.toString();
            // an array property that is null is the empty list (Bugs-04 5.2); it was nil
            assertTrue(facts.contains("(tagged\n    (tags)\n)"), facts);
            assertTrue(
                    facts.contains("(sale\n    (region \"a b\")\n    (amount 5)\n    (m 1 x)\n)"),
                    facts);
            assertTrue(facts.contains("(S (Region Dimension)"), facts);
        } finally {
            engine.close();
        }
    }

    // ---- Bugs-03 7.11: a query's result was [[Ljava.lang.Object;@...]

    @Test
    public void theConsoleShowsTheFactsOfAQuery() {
        Rete engine = new Rete();
        try {
            StringChannel channel = engine.getMessageRouter().openChannel("console");
            channel.executeCommand(
                    "(deftemplate p (slot n)) (assert (p (n 1))) (assert (p (n 2))) (defquery q"
                            + " (declare (variables ?x)) (p (n ?x)) (p (n 2)))",
                    true);
            List<MessageEvent> events = new ArrayList<>();
            channel.fillEventList(events);
            events.clear();
            channel.executeCommand("(run-query q 1)", true);
            channel.fillEventList(events);
            assertEquals("f-2 (p (n 1) ) f-3 (p (n 2) )", new ConsoleText().of(events).strip());
        } finally {
            engine.close();
        }
    }
}
