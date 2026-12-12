package woolfel.rete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.morendo.rete.Fact;
import org.morendo.rete.Rete;
import org.morendo.rete.exception.RetractException;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The engine's methods that take and give facts as maps. */
public class DerivedTemplatesTest {

    private static String run(Rete engine, String clips) {
        StringWriter out = new StringWriter();
        engine.addPrintWriter("test", out);
        try {
            engine.loadRuleset(new ByteArrayInputStream(clips.getBytes(StandardCharsets.UTF_8)));
        } finally {
            engine.removePrintWriter("test");
        }
        return out.toString().strip().replace(System.lineSeparator(), "|");
    }

    // ---- facts as maps

    private static final String TEMPLATES =
            """
            (deftemplate p (slot a) (slot b (default 7)) (slot n (type INTEGER))
              (multislot items))
            (defrule r (p (a ?a)) => (printout t "r " ?a crlf))
            """;

    @Test
    public void assertFactTakesAMap() throws Exception {
        Rete engine = new Rete();
        try {
            run(engine, TEMPLATES);
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("a", null);
            values.put("items", Arrays.asList("x", null, 3));
            Fact fact = engine.assertFact("p", values);
            assertEquals(2, fact.getFactId());
            Fact other = engine.assertFact("p", Map.of("a", "text", "n", 5));
            // the equal fact that is there already
            assertSame(other, engine.assertFact("p", Map.of("a", "text", "n", 5)));
            List<Map<String, Object>> rows = engine.getFactValues("p");
            assertEquals(2, rows.size());
            assertEquals(List.of("a", "b", "n", "items"), new ArrayList<>(rows.get(0).keySet()));
            assertNull(rows.get(0).get("a"));
            assertEquals("7", String.valueOf(rows.get(0).get("b")));
            assertEquals(Arrays.asList("x", null, 3), rows.get(0).get("items"));
            assertEquals("text", rows.get(1).get("a"));
            assertEquals(List.of(), rows.get(1).get("items"));

            assertEquals(
                    "no template named nosuch",
                    assertThrows(
                                    IllegalArgumentException.class,
                                    () -> engine.assertFact("nosuch", Map.of("a", 1)))
                            .getMessage());
            assertEquals(
                    "template p has no slot named zz",
                    assertThrows(
                                    IllegalArgumentException.class,
                                    () -> engine.assertFact("p", Map.of("zz", 1)))
                            .getMessage());
            assertThrows(
                    IllegalArgumentException.class,
                    () -> engine.assertFact("p", Map.of("n", "not a number")));
            assertEquals(2, engine.getFactValues("p").size());
            assertEquals(List.of(), engine.getFactValues("nosuch"));
            assertEquals(List.of(), engine.getSlotNames("nosuch"));
        } finally {
            engine.close();
        }
    }

    @Test
    public void symbolsComeBackAsText() throws Exception {
        Rete engine = new Rete();
        try {
            run(engine, TEMPLATES + "(assert (p (a word) (items one \"two\")))");
            assertEquals(
                    row("a", "word", "b", 7L, "n", 0L, "items", List.of("one", "two")),
                    longs(engine.getFactValues("p")).get(0));
        } finally {
            engine.close();
        }
    }

    @Test
    public void modifyFactChangesTheGivenSlots() throws Exception {
        Rete engine = new Rete();
        try {
            run(engine, TEMPLATES);
            Fact fact = engine.assertFact("p", Map.of("a", 1, "n", 2));
            assertEquals(1, engine.fire());
            // nothing differs: the same fact, and the rule is not activated again
            assertSame(fact, engine.modifyFact(fact, Map.of("a", 1)));
            assertEquals(0, engine.fire());

            Map<String, Object> change = new LinkedHashMap<>();
            change.put("a", 5);
            change.put("n", null);
            Fact changed = engine.modifyFact(fact, change);
            assertEquals(fact.getFactId(), changed.getFactId());
            assertFalse(changed == fact);
            assertEquals(1, engine.fire());
            assertEquals(
                    row("a", 5L, "b", 7L, "n", null, "items", List.of()),
                    longs(engine.getFactValues("p")).get(0));
            // the fact given may be the one before an earlier modify
            Fact again = engine.modifyFact(fact, Map.of("items", List.of("q")));
            assertEquals(List.of("q"), engine.getFactValues("p").get(0).get("items"));
            assertSame(again, engine.currentFact(fact));

            assertEquals(
                    "template p has no slot named zz",
                    assertThrows(
                                    IllegalArgumentException.class,
                                    () -> engine.modifyFact(fact, Map.of("zz", 1)))
                            .getMessage());
            assertThrows(
                    IllegalArgumentException.class,
                    () -> engine.modifyFact(fact, Map.of("n", "text")));
            assertEquals(5, engine.getFactValues("p").get(0).get("a"));

            engine.retractFact(again);
            assertThrows(RetractException.class, () -> engine.modifyFact(fact, Map.of("a", 1)));
            assertNotNull(engine.getFactValues("p"));
            assertEquals(0, engine.getFactValues("p").size());
        } finally {
            engine.close();
        }
    }

    private static Map<String, Object> row(Object... pairs) {
        Map<String, Object> row = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            row.put((String) pairs[i], pairs[i + 1]);
        }
        return row;
    }

    /** The rows with every whole number as a Long, whatever the parser made of it. */
    private static List<Map<String, Object>> longs(List<Map<String, Object>> rows) {
        List<Map<String, Object>> all = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                Object value = entry.getValue();
                boolean whole =
                        value instanceof Number n
                                && n.doubleValue() == Math.rint(n.doubleValue())
                                && !(value instanceof Double)
                                && !(value instanceof Float);
                copy.put(entry.getKey(), whole ? (Object) ((Number) value).longValue() : value);
            }
            all.add(copy);
        }
        return all;
    }
}
