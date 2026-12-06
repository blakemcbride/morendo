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
package woolfel.rete;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.morendo.rete.Constants;
import org.morendo.rete.Fact;
import org.morendo.rete.NSFact;
import org.morendo.rete.Rete;
import org.morendo.rete.TemporalFact;
import org.morendo.rete.exception.AssertException;

import woolfel.examples.model.Account;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.ObjectOutputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javax.tools.ToolProvider;

/** Java objects as facts (Bugs-03 5). */
public class Bugs03BeanTest {

    /** A bean the engine listens to. */
    public static class Bean {

        private final PropertyChangeSupport support = new PropertyChangeSupport(this);
        private int count = 1;

        public int getCount() {
            return this.count;
        }

        public void setCount(int count) {
            int old = this.count;
            this.count = count;
            changed("count", old, count);
        }

        protected void changed(String property, Object old, Object value) {
            this.support.firePropertyChange(property, old, value);
        }

        public void addPropertyChangeListener(PropertyChangeListener listener) {
            this.support.addPropertyChangeListener(listener);
        }

        public void removePropertyChangeListener(PropertyChangeListener listener) {
            this.support.removePropertyChangeListener(listener);
        }

        int listeners() {
            return this.support.getPropertyChangeListeners().length;
        }
    }

    public static class SubBean extends Bean {}

    /** Runs CLIPS text in an engine that has the objects' classes; answers what it prints. */
    static String run(Rete engine, String clips) {
        StringWriter out = new StringWriter();
        engine.addPrintWriter("test", out);
        try {
            engine.loadRuleset(new ByteArrayInputStream(clips.getBytes(StandardCharsets.UTF_8)));
        } finally {
            engine.removePrintWriter("test");
        }
        return out.toString().strip().replace(System.lineSeparator(), "|");
    }

    // ---- 5.1: an object asserted under its superclass's template

    @Test
    public void anObjectOfASubclassKeepsItsFact() throws Exception {
        Rete engine = new Rete();
        try {
            engine.declareObject(Bean.class, "bean");
            SubBean bean = new SubBean();
            engine.assertObject(bean, "bean", false, true);
            run(engine, "(defrule r (bean (count ?c)) => (printout t \"count \" ?c crlf))");
            assertEquals("count 1", run(engine, "(fire)"));
            bean.setCount(5);
            assertEquals("count 5", run(engine, "(fire)"));
            assertEquals(
                    "count 7",
                    run(
                            engine,
                            "(bind ?f (nth$ 1 (find-fact ((?b bean)) TRUE)))"
                                    + "(modify ?f (count 7))(fire)"));
            assertEquals(7, bean.getCount());
            engine.retractObject(bean);
            assertEquals(0, bean.listeners());
            bean.setCount(9);
            assertEquals("", run(engine, "(fire)"));
        } finally {
            engine.close();
        }
    }

    // ---- 5.3: writing properties

    public enum Color {
        RED,
        GREEN
    }

    /** A bean with properties of many types. */
    public static class Typed {

        private final Map<String, Object> values = new HashMap<>();
        private int number = 9;

        public int getNumber() {
            return this.number;
        }

        public void setNumber(int number) {
            this.number = number;
        }

        public byte getSmall() {
            return (Byte) this.values.getOrDefault("small", (byte) 3);
        }

        public void setSmall(byte small) {
            this.values.put("small", small);
        }

        public float getRatio() {
            return (Float) this.values.getOrDefault("ratio", 0.1f);
        }

        public void setRatio(float ratio) {
            this.values.put("ratio", ratio);
        }

        public char getLetter() {
            return (Character) this.values.getOrDefault("letter", 'x');
        }

        public void setLetter(char letter) {
            this.values.put("letter", letter);
        }

        public Color getColor() {
            return (Color) this.values.getOrDefault("color", Color.RED);
        }

        public void setColor(Color color) {
            this.values.put("color", color);
        }

        public Date getDate() {
            return (Date) this.values.get("date");
        }

        public void setDate(Date date) {
            this.values.put("date", date);
        }

        public LocalDate getDay() {
            return (LocalDate) this.values.get("day");
        }

        public void setDay(LocalDate day) {
            this.values.put("day", day);
        }

        public int[] getNumbers() {
            return (int[]) this.values.getOrDefault("numbers", new int[] {1});
        }

        public void setNumbers(int[] numbers) {
            this.values.put("numbers", numbers);
        }

        @SuppressWarnings("unchecked")
        public List<String> getTags() {
            return (List<String>) this.values.get("tags");
        }

        public void setTags(List<String> tags) {
            this.values.put("tags", tags);
        }

        public String getName() {
            return (String) this.values.get("name");
        }

        public void setName(String name) {
            if ("bad".equals(name)) {
                throw new IllegalStateException("no such name");
            }
            this.values.put("name", name);
        }
    }

    /** An engine with a Typed object, f-2, also in the variable ?o. */
    private static Rete typed(Typed bean) throws Exception {
        Rete engine = new Rete();
        engine.declareObject(Typed.class, "typed");
        engine.declareDefglobal("o", bean);
        engine.assertObject(bean, "typed", false, true);
        return engine;
    }

    @Test
    public void aPropertyTakesTheValuesOfItsType() throws Exception {
        for (String write :
                new String[] {
                    "(set-member ?o %s %s)\n", "(modify 2 (%s %s))\n",
                }) {
            Typed bean = new Typed();
            Rete engine = typed(bean);
            try {
                run(engine, write.formatted("number", "12.0"));
                run(engine, write.formatted("color", "GREEN"));
                run(engine, write.formatted("date", "\"2026-01-02T03:04:05Z\""));
                run(engine, write.formatted("day", "\"2026-01-02\""));
                run(engine, write.formatted("numbers", "(create$ 4 5)"));
                run(engine, write.formatted("tags", "(create$ a \"b c\")"));
                assertEquals(12, bean.getNumber());
                assertEquals(Color.GREEN, bean.getColor());
                assertEquals(Instant.parse("2026-01-02T03:04:05Z"), bean.getDate().toInstant());
                assertEquals(LocalDate.of(2026, 1, 2), bean.getDay());
                assertArrayEquals(new int[] {4, 5}, bean.getNumbers());
                assertEquals(List.of("a", "b c"), bean.getTags());
                // what the type cannot hold is an error, and changes nothing
                for (String wrong :
                        new String[] {
                            "number 5.7",
                            "number 99999999999",
                            "small 300",
                            "ratio 1e300",
                            "color BLUE",
                            "letter ab",
                            "date tomorrow",
                            "numbers (create$ 1 2.5)",
                            "name bad",
                        }) {
                    String[] part = wrong.split(" ", 2);
                    String text = write.formatted(part[0], part[1]);
                    assertThrows(RuntimeException.class, () -> run(engine, text), text);
                }
                assertEquals(12, bean.getNumber());
                assertEquals(3, bean.getSmall());
                assertEquals(0.1f, bean.getRatio());
                assertArrayEquals(new int[] {4, 5}, bean.getNumbers());
            } finally {
                engine.close();
            }
        }
    }

    @Test
    public void aModifyWritesAllPropertiesOrNone() throws Exception {
        Typed bean = new Typed();
        bean.setName("first");
        Rete engine = typed(bean);
        try {
            for (String second : new String[] {"(color BLUE)", "(name bad)"}) {
                assertThrows(
                        RuntimeException.class,
                        () -> run(engine, "(modify 2 (number 10) " + second + ")"));
                assertEquals(9, bean.getNumber());
                assertEquals("9", run(engine, "(printout t (fact-slot-value 2 number))"));
            }
            assertEquals("first", bean.getName());
            // the color it has: no change, so the rule does not fire again
            run(
                    engine,
                    "(defrule r ?f <- (typed (color ?c)) => (printout t \"r\" crlf)"
                            + " (modify ?f (color RED)))");
            assertEquals("r", run(engine, "(fire 5)"));
        } finally {
            engine.close();
        }
    }

    @Test
    public void setMemberRefusesAnUndeclaredClass() throws Exception {
        Rete engine = typed(new Typed());
        try {
            engine.declareDefglobal("b", new Bean());
            String text =
                    assertThrows(
                                    RuntimeException.class,
                                    () -> run(engine, "(set-member ?b count 2)"))
                            .getMessage();
            assertTrue(text.contains("Bean is not a declared class"), text);
        } finally {
            engine.close();
        }
    }

    public static class Overloaded {

        public String size(int n) {
            return "int";
        }

        public String size(long n) {
            return "long";
        }

        public String paint(Color color) {
            return "color " + color;
        }
    }

    @Test
    public void aCallTakesTheMethodThatHoldsItsArguments() throws Exception {
        Rete engine = new Rete();
        try {
            engine.declareDefglobal("o", new Overloaded());
            assertEquals(
                    "long color GREEN",
                    run(
                            engine,
                            "(printout t (call ?o size 99999999999) \" \""
                                    + " (call ?o paint GREEN))"));
            assertThrows(RuntimeException.class, () -> run(engine, "(call ?o paint BLUE)"));
        } finally {
            engine.close();
        }
    }

    // ---- 5.2: matching enum, char and float properties

    @Test
    public void enumCharAndFloatPropertiesMatchByValue() throws Exception {
        Rete engine = typed(new Typed());
        try {
            run(engine, "(deftemplate want (slot v)) (deftemplate hit (slot v))");
            for (String pattern :
                    new String[] {
                        "(typed (color RED))",
                        "(typed (color \"RED\"))",
                        "(typed (color RED|BLUE))",
                        "(typed (color ~GREEN))",
                        "(typed (letter x))",
                        "(typed (letter \"x\"))",
                        "(typed (ratio 0.1))",
                        "(typed (ratio ?r&:(= ?r 0.1)))",
                        "(typed (color ?c&:(eq ?c RED)))",
                        "(want (v ?v)) (typed (color ?v))",
                        "(want (v ?v)) (typed (letter ?v))",
                        "(want (v ?v)) (typed (ratio ?v))",
                        "(typed (ratio ?v)) (want (v ?v))",
                    }) {
                String rule = "(defrule r " + pattern + " => (printout t \"yes\" crlf))";
                String facts =
                        "(assert (want (v RED)))(assert (want (v x)))(assert (want (v 0.1)))";
                assertEquals("yes", run(engine, facts + rule + "(fire)(undefrule r)"), pattern);
            }
            for (String pattern :
                    new String[] {
                        "(typed (color ~RED))",
                        "(typed (letter ~x))",
                        "(typed (ratio ~0.1))",
                        "(typed (ratio ?r&:(> ?r 0.1)))",
                        "(want (v ?v)) (typed (color ?v&GREEN))",
                    }) {
                String rule = "(defrule r " + pattern + " => (printout t \"yes\" crlf))";
                assertEquals("", run(engine, rule + "(fire)(undefrule r)"), pattern);
            }
            // a fact that holds the constant is the same fact as one that holds the word
            run(engine, "(defrule copy (typed (color ?c)) => (assert (hit (v ?c))))(fire)");
            run(engine, "(assert (hit (v RED)))");
            assertEquals(
                    "1", run(engine, "(printout t (length$ (find-all-facts ((?h hit)) TRUE)))"));
        } finally {
            engine.close();
        }
    }

    // ---- 4.2: the object and the template of definstance may be calls or variables

    @Test
    public void definstanceTakesACall() throws Exception {
        Rete engine = new Rete();
        try {
            assertEquals(
                    "2",
                    run(
                                    engine,
                                    """
                                    (defclass woolfel.examples.model.Account account)
                                    (bind ?t account)
                                    (definstance (new woolfel.examples.model.Account) ?t)
                                    (definstance (new woolfel.examples.model.Account)
                                      (sym-cat acc ount))
                                    (printout t (length$ (find-all-facts ((?b account)) TRUE)))
                                    """)
                            .replace("account|", ""));
        } finally {
            engine.close();
        }
    }

    // ---- 5.4: an array property changed in place

    public static class Tagged {

        private final String[] tags = {"a", "b"};

        public String[] getTags() {
            return this.tags;
        }
    }

    @Test
    public void aShadowFactHasItsOwnArray() throws Exception {
        Rete engine = new Rete();
        try {
            engine.declareObject(Tagged.class, "tagged");
            run(
                    engine,
                    """
                    (deftemplate t (slot v) (multislot m))
                    (defrule r (tagged (tags $?x)) (t (v ?v) (m $?x)) => (printout t ?v " "))
                    """);
            Tagged object = new Tagged();
            engine.assertObject(object, "tagged", false, true);
            run(engine, "(assert (t (v 1) (m a b)) (t (v 2) (m z b)))");
            object.tags[0] = "z";
            assertEquals("(\"a\" \"b\")", run(engine, "(printout t (fact-slot-value 2 tags))"));
            engine.modifyObject(object);
            // only the new tags match (the activation of the old ones stayed)
            assertEquals("2", run(engine, "(fire)"));
            engine.retractObject(object);
            assertEquals("", run(engine, "(assert (t (v 3) (m z b)) (t (v 4) (m a b)))(fire)"));
        } finally {
            engine.close();
        }
    }

    // ---- 5.5: a class with an indexed getter

    public static class Indexed {

        public String getName() {
            return "n";
        }

        public String getItem(int index) {
            return "item " + index;
        }

        public String[] getParts() {
            return new String[] {"p", "q"};
        }

        public String getParts(int index) {
            return getParts()[index];
        }
    }

    @Test
    public void aClassWithAnIndexedGetterIsDeclared() throws Exception {
        Rete engine = new Rete();
        try {
            engine.declareObject(Indexed.class, "indexed");
            engine.assertObject(new Indexed(), "indexed", true, true);
            assertEquals(
                    "n p q (name parts)",
                    run(
                            engine,
                            """
                            (defrule r ?f <- (indexed (name ?n) (parts ?a ?b)) =>
                              (printout t ?n " " ?a " " ?b " " (fact-slot-names ?f)))
                            (fire)
                            """));
        } finally {
            engine.close();
        }
    }

    // ---- 5.6: assertTemporalObject

    @Test
    public void aStaticTemporalObjectHasItsWindow() throws Exception {
        for (boolean isStatic : new boolean[] {true, false}) {
            Rete engine = new Rete();
            try {
                engine.declareObject(Bean.class, "bean");
                Instant from = Instant.now();
                Bean bean = new Bean();
                engine.assertTemporalObject(bean, "bean", from, from.plusSeconds(60), isStatic);
                TemporalFact fact = (TemporalFact) engine.getFactById(2);
                assertEquals(from.toEpochMilli(), fact.getEffectiveTime());
                assertEquals(from.plusSeconds(60).toEpochMilli(), fact.getExpirationTime());
                assertEquals(isStatic ? 0 : 1, bean.listeners());
            } finally {
                engine.close();
            }
        }
    }

    @Test
    public void aTemporalObjectNeedsADeclaredClass() {
        Rete engine = new Rete();
        try {
            Instant from = Instant.now();
            assertThrows(
                    AssertException.class,
                    () -> engine.assertTemporalObject(new Bean(), null, from, from, false));
            assertThrows(
                    AssertException.class,
                    () -> engine.assertTemporalObject(new Bean(), "bean", from, from, true));
        } finally {
            engine.close();
        }
    }

    // ---- 5.7: objects without a shadow fact, reset, definstance and macros

    public static class Plain {

        private String name = "none";
        private int age;
        private boolean z;
        private byte small;
        private String[] tags = {};

        public String getName() {
            return this.name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public int getAge() {
            return this.age;
        }

        public void setAge(int age) {
            this.age = age;
        }

        public boolean isZ() {
            return this.z;
        }

        public void setZ(boolean z) {
            this.z = z;
        }

        public byte getSmall() {
            return this.small;
        }

        public void setSmall(byte small) {
            this.small = small;
        }

        public String[] getTags() {
            return this.tags;
        }

        public void setTags(String[] tags) {
            this.tags = tags;
        }

        /** No setter. */
        public String getKind() {
            return "plain";
        }
    }

    @Test
    public void modifyObjectKeepsAFactWithoutAShadow() throws Exception {
        Rete engine = new Rete();
        try {
            engine.declareObject(Plain.class, "plain");
            Plain plain = new Plain();
            engine.assertObject(plain, "plain", false, false);
            assertTrue(engine.getFactById(2) instanceof NSFact);
            plain.setAge(7);
            engine.modifyObject(plain);
            assertTrue(engine.getFactById(2) instanceof NSFact);
            // read from the object itself
            plain.setAge(8);
            assertEquals("8", run(engine, "(printout t (fact-slot-value 2 age))"));
        } finally {
            engine.close();
        }
    }

    @Test
    public void resetRenewsTheTimeOfAnObject() throws Exception {
        Rete engine = new Rete();
        try {
            engine.declareObject(Plain.class, "plain");
            engine.assertObject(new Plain(), "plain", true, true);
            engine.assertObject(new Plain(), "plain", false, false);
            long asserted = System.currentTimeMillis();
            while (System.currentTimeMillis() <= asserted) {
                Thread.sleep(1);
            }
            run(engine, "(reset)");
            int objects = 0;
            for (Fact fact : engine.getAllFacts()) {
                if (fact.getObjectInstance() instanceof Plain) {
                    objects++;
                    assertTrue(fact.timeStamp() > asserted);
                }
            }
            assertEquals(2, objects);
        } finally {
            engine.close();
        }
    }

    @Test
    public void definstanceEvaluatesTheProperties() throws Exception {
        Rete engine = new Rete();
        try {
            engine.declareObject(Plain.class, "plain");
            String name = Plain.class.getName();
            assertEquals(
                    "x 3 TRUE (\"a\" \"b\")",
                    run(
                            engine,
                            """
                            (bind ?n x)
                            (definstance (CLASS (name ?n) (age (+ 1 2)) (z TRUE) (tags a b)) plain)
                            (do-for-all-facts ((?p plain)) TRUE
                              (printout t ?p:name " " ?p:age " " ?p:z " " ?p:tags))
                            """
                                    .replace("CLASS", name)));
            for (String wrong : new String[] {"(nme x)", "(age x)", "(kind x)", "(name)"}) {
                assertThrows(
                        RuntimeException.class,
                        () -> run(engine, "(definstance (" + name + " " + wrong + ") plain)"),
                        wrong);
            }
        } finally {
            engine.close();
        }
    }

    /** Where a class was loaded from; the launcher has a class path of its own. */
    private static Path location(Class<?> type) throws Exception {
        return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    @Test
    public void generatedMacrosCompileAndWork(@TempDir Path dir) throws Exception {
        String old = System.getProperty(Constants.WORKING_DIRECTORY_PROPERTY);
        System.setProperty(Constants.WORKING_DIRECTORY_PROPERTY, dir.toString());
        Rete engine = new Rete();
        try {
            engine.declareObject(Plain.class, "plain");
            run(engine, "(generate-macro " + Plain.class.getName() + ")");
            List<String> arguments = new ArrayList<>(List.of("-cp"));
            arguments.add(location(Rete.class) + File.pathSeparator + location(Plain.class));
            try (Stream<Path> files = Files.walk(dir)) {
                files.filter(f -> f.toString().endsWith(".java"))
                        .forEach(f -> arguments.add(f.toString()));
            }
            assertEquals(2 + 2 * 6, arguments.size());
            // a mark that shows the macro is what reads the property
            for (String file : arguments) {
                if (file.endsWith("ReadKind.java")) {
                    Path kind = Path.of(file);
                    Files.writeString(
                            kind, Files.readString(kind).replace("getKind()", "getKind() + \"!\""));
                }
            }
            ByteArrayOutputStream errors = new ByteArrayOutputStream();
            int rc =
                    ToolProvider.getSystemJavaCompiler()
                            .run(null, null, errors, arguments.toArray(new String[0]));
            assertEquals(0, rc, errors.toString(StandardCharsets.UTF_8));
            run(engine, "(use-macro " + Plain.class.getName() + ")");
            Plain plain = new Plain();
            engine.assertObject(plain, "plain", false, true);
            assertEquals(
                    "TRUE 5 plain!",
                    run(
                            engine,
                            """
                            (modify 2 (z TRUE) (small 5) (tags q))
                            (do-for-all-facts ((?p plain)) TRUE
                              (printout t ?p:z " " ?p:small " " ?p:kind))
                            """));
            assertTrue(plain.isZ());
            assertArrayEquals(new String[] {"q"}, plain.getTags());
            assertThrows(RuntimeException.class, () -> run(engine, "(modify 2 (kind other))"));
            assertThrows(RuntimeException.class, () -> run(engine, "(generate-macro no.Such)"));
        } finally {
            engine.close();
            if (old == null) {
                System.clearProperty(Constants.WORKING_DIRECTORY_PROPERTY);
            } else {
                System.setProperty(Constants.WORKING_DIRECTORY_PROPERTY, old);
            }
        }
    }

    // ---- 5.8: the names of nested classes

    @Test
    public void classFunctionsTakeANestedClass() {
        Rete engine = new Rete();
        try {
            String name = Plain.class.getName();
            assertEquals(
                    "TRUE TRUE TRUE TRUE FALSE",
                    run(
                            engine,
                            """
                            (bind ?p (new CLASS))
                            (bind ?q (new SOURCE))
                            (printout t (instanceof ?p CLASS) " " (instanceof ?q SOURCE))
                            (load-package woolfel.rete)
                            (printout t " " (instanceof (new Bugs03BeanTest$Plain) CLASS))
                            (load-package CLASS)
                            (printout t " " (instanceof ?q Bugs03BeanTest$Plain))
                            (printout t " " (instanceof ?p java.util.Map$Entry))
                            """
                                    .replace("CLASS", name)
                                    .replace("SOURCE", name.replace('$', '.'))));
            assertThrows(RuntimeException.class, () -> run(engine, "(new woolfel.rete.No$Such)"));
        } finally {
            engine.close();
        }
    }

    // ---- 7.9: batch-objects answered FALSE when it had asserted the objects

    @Test
    public void batchObjectsAnswersWhetherItWorked(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("accounts.ser");
        Account account = new Account();
        account.setFirst("ann");
        try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(file))) {
            out.writeObject(new ArrayList<>(List.of(account)));
        }
        for (String function : List.of("batch-objects", "batch-static-objects")) {
            String call = "(printout t (" + function + " \"" + file + "\"))";
            Rete engine = new Rete();
            try {
                String refused = run(engine, call);
                assertTrue(refused.contains("Account is not declared"), refused);
                assertTrue(refused.endsWith("FALSE"), refused);
                engine.declareObject(Account.class);
                assertEquals("TRUE", run(engine, call));
                assertEquals(1, engine.getObjects().size());
            } finally {
                engine.close();
            }
        }
    }

    // ---- 9.1: what the manual says of the Java calls

    @Test
    public void theEngineCallsDoWhatTheManualSays() throws Exception {
        Rete engine = new Rete();
        try {
            assertTrue(engine.build("(deftemplate p (slot n)) (defrule r (p (n 1)) => )"));
            assertNotNull(engine.findTemplate("p"));
            int facts = engine.getAllFacts().size();
            assertFalse(engine.build("(assert (p (n 1)))"));
            assertEquals(facts, engine.getAllFacts().size());
            assertFalse(engine.build("(defrule bad (p (n 1)) => (nosuch))"));
            assertFalse(engine.build("(defrule bad (p (n 1)"));
            assertTrue(
                    engine.loadRuleset(
                            new ByteArrayInputStream(
                                    "(assert (p (n 1)))".getBytes(StandardCharsets.UTF_8))));
            assertEquals(facts + 1, engine.getAllFacts().size());

            assertTrue(run(engine, "(printout t (build \")\"))").endsWith("FALSE"));

            run(engine, "(defglobal ?*limit* = 5)");
            assertEquals("5", String.valueOf(engine.getDefglobalValue("*limit*")));
            engine.declareDefglobal("*limit*", 18);
            assertEquals("18", run(engine, "(printout t ?*limit*)"));
        } finally {
            engine.close();
        }
    }

    @Test
    public void modifyObjectReachesAStaticObject() throws Exception {
        Rete engine = new Rete();
        try {
            engine.declareObject(Account.class, "Account");
            Account account = new Account();
            account.setFirst("ann");
            engine.assertObject(account, null, true, true);
            run(engine, "(defrule r (Account (first \"bob\")) => (printout t bob))");
            account.setFirst("bob");
            assertEquals("0", run(engine, "(printout t (fire))"));
            engine.modifyObject(account);
            assertEquals("bob1", run(engine, "(printout t (fire))"));
        } finally {
            engine.close();
        }
    }

    @Test
    public void aCloseHookThatFailsDoesNotStopTheOthers() {
        Rete engine = new Rete();
        List<String> ran = new ArrayList<>();
        engine.addCloseHook(() -> ran.add("one"));
        engine.addCloseHook(
                () -> {
                    throw new IllegalStateException("two");
                });
        engine.addCloseHook(() -> ran.add("three"));
        engine.close();
        assertEquals(List.of("one", "three"), ran);
        assertTrue(engine.isClosed());
    }
}
