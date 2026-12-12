package woolfel.rete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.morendo.rete.Fact;
import org.morendo.rete.Rete;
import org.morendo.rete.RuleBase;
import org.morendo.rete.exception.RetractException;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Templates worked out from the rules ({@link RuleBase#deriveTemplates}, {@code derive-templates})
 * and the engine's methods that take and give facts as maps.
 */
public class DerivedTemplatesTest {

    /** Every construct that names a fact, and one template written out. */
    private static final String ALL =
            """
            (deftemplate kept (slot a) (multislot items))
            (deffacts base (level (minimum 10)) (kept (a 1) (items x y)))
            (deffunction note (?t) (assert (log (text ?t))))
            (defrule r1
              ?o <- (orders (order_id ?id) (amount ?a&:(> ?a 5)))
              (not (hold (order_id ?id)))
              (exists (payment (customer ?c)))
              (or (vip (level gold)) (vip2 (rank 1)))
              (forall (item (order_id ?id) (sku ?s)) (stock (sku ?s) (qty ?q&:(> ?q 0))))
              (not (and (block (order_id ?id)) (reason (code ?k))))
              (kept (a ?x))
            =>
              (if (> ?a 100) then (assert (big (order_id ?id) (extra (+ ?a 1)))))
              (modify ?o (flagged yes))
              (duplicate ?o (copy_of ?id))
              (note "x"))
            (defquery q (declare (variables ?z)) (thing (zed ?z) (other ?o)))
            (deffunction total ()
              (bind ?s 0)
              (do-for-all-facts ((?f line)) (> ?f:price 1) (bind ?s (+ ?s ?f:qty)))
              ?s)
            (defrule r2 (vip (level ?l)) => (assert-temporal (tfact (expiration-time 5) (v 1))))
            """;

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

    @Test
    public void everyConstructThatNamesAFactGivesItsSlots() {
        RuleBase base = new RuleBase().eval(ALL).deriveTemplates();
        assertEquals(
                """
                (deftemplate level (slot minimum))
                (deftemplate log (slot text))
                (deftemplate orders (slot order_id) (slot amount) (slot flagged) (slot copy_of))
                (deftemplate hold (slot order_id))
                (deftemplate payment (slot customer))
                (deftemplate vip (slot level))
                (deftemplate item (slot order_id) (slot sku))
                (deftemplate stock (slot sku) (slot qty))
                (deftemplate block (slot order_id))
                (deftemplate reason (slot code))
                (deftemplate big (slot order_id) (slot extra))
                (deftemplate vip2 (slot rank))
                (deftemplate thing (slot zed) (slot other))
                (deftemplate line (slot price) (slot qty))
                (deftemplate tfact (slot v))
                """,
                base.derivedTemplates());
        Rete engine = base.newEngine();
        try {
            // the template that was written is used as written
            assertEquals(List.of("a", "items"), engine.getSlotNames("kept"));
            assertEquals(16, engine.getCurrentFocus().getTemplates().size() - templatesOfNew());
        } finally {
            engine.close();
        }
    }

    private static int templatesOfNew() {
        Rete fresh = new Rete();
        try {
            return fresh.getCurrentFocus().getTemplates().size();
        } finally {
            fresh.close();
        }
    }

    @Test
    public void rulesRunOnDerivedTemplates() throws Exception {
        RuleBase base =
                new RuleBase()
                        .eval(
                                """
                                (deffacts levels (level (minimum 1000) (percent 5)))
                                (defrule large-order
                                  (level (minimum ?min) (percent ?p))
                                  (orders (order_id ?id) (amount ?a&:(>= ?a ?min)))
                                =>
                                  (assert (discount (order_id ?id) (percent ?p))))
                                (defrule no-orders
                                  (customer (customer_id ?c))
                                  (not (orders (customer_id ?c)))
                                =>
                                  (assert (notice (customer_id ?c))))
                                """)
                        .deriveTemplates("_row")
                        .eval("(reset)");
        Rete engine = base.newEngine();
        try {
            assertEquals(
                    List.of("order_id", "amount", "customer_id", "_row"),
                    engine.getSlotNames("orders"));
            engine.assertFact("customer", Map.of("customer_id", 1));
            engine.assertFact("customer", Map.of("customer_id", 2));
            // equal but for the extra slot: two facts
            engine.assertFact(
                    "orders", row("order_id", 7, "amount", 1500, "customer_id", 1, "_row", 1));
            engine.assertFact(
                    "orders", row("order_id", 7, "amount", 1500, "customer_id", 1, "_row", 2));
            assertEquals(3, engine.fire());
            assertEquals(
                    List.of(row("order_id", 7L, "percent", 5L, "_row", null)),
                    longs(engine.getFactValues("discount")));
            assertEquals(
                    List.of(row("customer_id", 2L, "_row", null)),
                    longs(engine.getFactValues("notice")));
        } finally {
            engine.close();
        }
    }

    @Test
    public void aSlotMentionedInALaterSourceIsInTheTemplate() {
        RuleBase base =
                new RuleBase()
                        .eval("(defrule a (orders (order_id ?id)) => )")
                        .deriveTemplates()
                        .eval("(defrule b (orders (amount ?a)) => (assert (seen (amount ?a))))");
        assertEquals(
                "(deftemplate orders (slot order_id) (slot amount))\n"
                        + "(deftemplate seen (slot amount))\n",
                base.derivedTemplates());
        // looked through once for the same steps
        assertSame(base.derivedTemplates(), base.derivedTemplates());
        base.eval("(defrule c (orders (status ?s)) => )");
        assertTrue(base.derivedTemplates().contains("(slot status)"));
        base.newEngine().close();
    }

    @Test
    public void aCopyIsExtendedWithoutChangingTheBase() throws Exception {
        RuleBase base =
                new RuleBase()
                        .eval(
                                "(defrule a (orders (order_id ?id)) => (assert (seen (order_id"
                                        + " ?id))))")
                        .deriveTemplates();
        RuleBase own =
                base.copy()
                        .eval(
                                "(defrule b (orders (amount ?a)) (seen (order_id ?id))"
                                        + " => (assert (big (amount ?a))))");
        assertEquals(
                "(deftemplate orders (slot order_id))\n(deftemplate seen (slot order_id))\n",
                base.derivedTemplates());
        assertEquals(
                "(deftemplate orders (slot order_id) (slot amount))\n"
                        + "(deftemplate seen (slot order_id))\n"
                        + "(deftemplate big (slot amount))\n",
                own.derivedTemplates());
        Rete engine = own.newEngine();
        try {
            engine.assertFact("orders", Map.of("order_id", 1, "amount", 9));
            assertEquals(2, engine.fire());
            assertEquals(1, engine.getFactValues("big").size());
        } finally {
            engine.close();
        }
        Rete plain = base.newEngine();
        try {
            assertEquals(List.of("order_id"), plain.getSlotNames("orders"));
            assertNull(plain.findTemplate("big"));
        } finally {
            plain.close();
        }
    }

    @Test
    public void withoutTheCallAnUnknownTemplateIsStillAnError() {
        RuleBase base = new RuleBase().eval("(defrule a (orders (order_id ?id)) => )");
        assertEquals("", base.derivedTemplates());
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, base::newEngine);
        assertTrue(e.getMessage().contains("orders"), e.getMessage());
    }

    @Test
    public void sourceThatDoesNotParseIsReportedWithItsOrigin() {
        RuleBase base =
                new RuleBase().eval("(defrule a (orders (order_id ?id) => )").deriveTemplates();
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, base::newEngine);
        assertTrue(e.getMessage().startsWith("text: "), e.getMessage());
    }

    @Test
    public void aBatchedFileIsLookedThroughToo(@TempDir Path dir) throws Exception {
        Path inner = dir.resolve("inner.clp");
        Files.writeString(inner, "(defrule in (stock (sku ?s)) => (assert (low (sku ?s))))\n");
        String path = inner.toString().replace("\\", "/");
        RuleBase base =
                new RuleBase()
                        .eval("(defrule out (stock (qty ?q)) => )\n(batch \"" + path + "\")")
                        .deriveTemplates();
        assertEquals(
                "(deftemplate stock (slot qty) (slot sku))\n(deftemplate low (slot sku))\n",
                base.derivedTemplates());
        Rete engine = base.newEngine();
        try {
            engine.assertFact("stock", Map.of("sku", "a1", "qty", 3));
            assertEquals(2, engine.fire());
            assertEquals(List.of(row("sku", "a1")), engine.getFactValues("low"));
        } finally {
            engine.close();
        }
    }

    @Test
    public void theShellFunctionDefinesTheTemplatesOfAFile(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("rules.clp");
        Files.writeString(
                file,
                """
                (deftemplate own (slot z))
                (defrule r (orders (order_id ?id)) (known (k ?k)) (own (z ?z))
                  => (assert (seen (order_id ?id))))
                """);
        String path = file.toString().replace("\\", "/");
        Rete engine = new Rete();
        try {
            assertEquals(
                    "(deftemplate orders|   (slot order_id))",
                    run(
                            engine,
                            "(deftemplate known (slot k) (slot j))\n"
                                    + "(derive-templates \""
                                    + path
                                    + "\")\n(ppdeftemplate orders)"));
            // the engine's template and the file's own are left alone
            assertEquals(List.of("k", "j"), engine.getSlotNames("known"));
            assertNull(engine.findTemplate("own"));
            assertEquals(List.of("order_id"), engine.getSlotNames("seen"));
            run(engine, "(batch \"" + path + "\")");
            engine.assertFact("orders", Map.of("order_id", 4));
            engine.assertFact("known", Map.of("k", 1));
            engine.assertFact("own", Map.of("z", 1));
            assertEquals(1, engine.fire());
            assertTrue(
                    run(engine, "(derive-templates \"" + path + ".none\")")
                            .startsWith("derive-templates: "));
        } finally {
            engine.close();
        }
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
