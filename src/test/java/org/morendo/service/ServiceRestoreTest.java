package org.morendo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.morendo.rete.Rete;

import woolfel.examples.model.Account;

import java.io.ObjectOutputStream;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** A pooled engine is put back as the application made it (Bugs-02 8.1, 8.2; Bugs-03 8). */
public class ServiceRestoreTest {

    /** A service of one application, its rules given as CLIPS text, with a pool of one engine. */
    static RuleService service(String clips) throws Exception {
        return service(clips, "");
    }

    /** The same with more of the application's JSON, each part ending in a comma. */
    static RuleService service(String clips, String more) throws Exception {
        Path config = Files.createTempFile("morendo-service", ".json");
        String contents = clips.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
        Files.writeString(
                config,
                """
                {"applications": [{%s"rulesets": [{"contents": "%s"}],
                  "minPool": 1, "maxPool": 1, "initialPool": 1, "checkoutTimeout": 2000,
                  "name": "restore"}],
                 "serviceName": "restore"}
                """
                        .formatted(more, contents));
        try {
            RuleService service = RuleServiceImpl.createInstance(config.toString());
            service.initialize();
            return service;
        } finally {
            Files.deleteIfExists(config);
        }
    }

    static RuleApplication app(RuleService service) {
        return (RuleApplication) service.getRuleApplications().get(0);
    }

    /** One request: fires the rules and answers what they printed. */
    static String request(RuleService service, Rete expected) throws Exception {
        RuleApplication app = app(service);
        EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
        assertNotNull(ctx);
        if (expected != null) {
            assertSame(expected, ctx.getRuleEngine(), "the pool's one engine");
        }
        int facts = ctx.getRuleEngine().getAllFacts().size();
        StringWriter out = new StringWriter();
        ctx.getRuleEngine().addPrintWriter("request", out);
        try {
            ctx.executeRules();
        } finally {
            ctx.getRuleEngine().removePrintWriter("request");
        }
        String text = facts + " " + out.toString().strip().replace(System.lineSeparator(), "|");
        ctx.close();
        return text;
    }

    @Test
    public void restoreBringsBackTheRulesetFacts() throws Exception {
        RuleService service =
                service(
                        """
                        (deftemplate item (slot n))
                        (assert (item (n 1)))
                        (defrule start => (printout t "start" crlf))
                        (defrule take ?f <- (item (n ?n)) => (printout t "take " ?n crlf) (retract ?f))
                        """);
        try {
            RuleApplication app = app(service);
            EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
            Rete engine = ctx.getRuleEngine();
            ctx.close();
            assertEquals("2 take 1|start", request(service, engine));
            // the request retracted the ruleset's item: the next one gets it back, and the rule
            // with no patterns fires again
            assertEquals("2 take 1|start", request(service, engine));
            assertEquals("2 take 1|start", request(service, engine));
        } finally {
            service.close();
        }
    }

    static final String RULES =
            """
            (deftemplate item (slot n))
            (assert (item (n 1)))
            (deffunction f () 1)
            (defglobal ?*g* = (+ 1 (f)))
            (defrule start => (printout t "start" crlf))
            (defrule take ?f <- (item (n ?n)) => (printout t "take " ?n crlf) (retract ?f))
            """;

    static void load(Rete engine, String clips) {
        engine.loadRuleset(
                new java.io.ByteArrayInputStream(
                        clips.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    @Test
    public void aClosedEngineIsReplaced() throws Exception {
        RuleService service = service(RULES);
        try {
            RuleApplication app = app(service);
            EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
            Rete first = ctx.getRuleEngine();
            load(first, "(exit)\n");
            ctx.close();
            // the closed engine is not handed out again: a new one takes its slot
            EnginePool pool = service.getEnginePool(app.getName(), app.getVersion());
            assertEquals(0, pool.createdCount());
            assertEquals("2 take 1|start", request(service, null));
            assertEquals(1, pool.createdCount());
        } finally {
            service.close();
        }
    }

    @Test
    public void aFailedRestoreFreesTheSlot() throws Exception {
        RuleService service = service(RULES);
        try {
            RuleApplication app = app(service);
            EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
            Rete first = ctx.getRuleEngine();
            // the defglobal's expression now fails when the restore resets it
            load(first, "(deffunction f () abc)\n");
            ctx.close();
            org.junit.jupiter.api.Assertions.assertTrue(first.isClosed());
            for (int i = 0; i < 3; i++) {
                assertEquals("2 take 1|start", request(service, null), "the pool still serves");
            }
        } finally {
            service.close();
        }
    }

    @Test
    public void rulesFiredByTheEngineAreRefreshed() throws Exception {
        RuleService service = service("(defrule start => (printout t \"start\" crlf))\n");
        try {
            RuleApplication app = app(service);
            for (int i = 0; i < 3; i++) {
                EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
                StringWriter out = new StringWriter();
                ctx.getRuleEngine().addPrintWriter("request", out);
                // the engine's own fire, not executeRules
                ctx.getRuleEngine().fire();
                ctx.getRuleEngine().removePrintWriter("request");
                ctx.close();
                assertEquals("start", out.toString().strip());
            }
        } finally {
            service.close();
        }
    }

    // ---- 8.3: initial data finds its class through the model URL

    @Test
    public void initialDataUsesTheApplicationClassLoader() throws Exception {
        Path dir = Files.createTempDirectory("morendo-model");
        Path source = dir.resolve("morendotest/Widget.java");
        Files.createDirectories(source.getParent());
        Files.writeString(
                source,
                """
                package morendotest;
                public class Widget {
                    private String name;
                    private int size;
                    public String getName() { return name; }
                    public void setName(String name) { this.name = name; }
                    public int getSize() { return size; }
                    public void setSize(int size) { this.size = size; }
                }
                """);
        assertEquals(
                0,
                javax.tools.ToolProvider.getSystemJavaCompiler()
                        .run(null, null, null, source.toString()));
        Path data = dir.resolve("widgets.json");
        Files.writeString(
                data, "[{\"name\": \"w1\", \"size\": 3}, {\"name\": \"w2\", \"size\": 5}]");
        Path config = dir.resolve("config.json");
        Files.writeString(
                config,
                """
                {"applications": [{
                  "models": [{"classList": ["morendotest.Widget"], "url": "%s"}],
                  "jsonData": [{"name": "morendotest.Widget", "url": "%s"}],
                  "rulesets": [{"contents": "(defrule big (morendotest.Widget (size ?s&:(> ?s 4)) (name ?n)) => (printout t \\"big \\" ?n crlf))"}],
                  "minPool": 1, "maxPool": 1, "initialPool": 1, "name": "widgets"}],
                 "serviceName": "widgets"}
                """
                        .formatted(dir.toUri().toString(), data.toString().replace("\\", "/")));
        RuleService service = RuleServiceImpl.createInstance(config.toString());
        try {
            service.initialize();
            assertEquals("3 big w2", request(service, null));
        } finally {
            service.close();
            try (java.util.stream.Stream<Path> files = Files.walk(dir)) {
                for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(file);
                }
            }
        }
    }

    // ---- Bugs-03 8.7: an Error, not only an exception, frees the slot

    @Test
    public void anErrorInTheRestoreFreesTheSlot() throws Exception {
        RuleService service = service(RULES);
        try {
            RuleApplication app = app(service);
            EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
            Rete first = ctx.getRuleEngine();
            // resetting the defglobal now recurses without end: a StackOverflowError
            load(first, "(deffunction f () (f))\n");
            ctx.close();
            org.junit.jupiter.api.Assertions.assertTrue(first.isClosed());
            for (int i = 0; i < 3; i++) {
                assertEquals("2 take 1|start", request(service, null), "the pool still serves");
            }
        } finally {
            service.close();
        }
    }

    // ---- Bugs-03 8.2: an engine that can't be put back is replaced

    @Test
    public void aRequestThatClearsItsEngineCostsOnlyThatEngine() throws Exception {
        RuleService service = service(RULES);
        try {
            RuleApplication app = app(service);
            for (String change :
                    new String[] {
                        "(clear)",
                        "(undefrule start)",
                        "(defrule extra => (printout t \"extra\" crlf))",
                        "(deffunction f () 2)"
                    }) {
                EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
                load(ctx.getRuleEngine(), change + "\n");
                ctx.close();
                assertEquals("2 take 1|start", request(service, null), "after " + change);
            }
            // a template or function of its own leaves the engine in the pool
            EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
            Rete engine = ctx.getRuleEngine();
            load(engine, "(deftemplate own (slot x))\n(deffunction own-f () 2)\n");
            ctx.close();
            assertEquals("2 take 1|start", request(service, engine));
        } finally {
            service.close();
        }
    }

    @Test
    public void anEngineWhoseDataDidNotLoadIsReplaced() throws Exception {
        Path dir = Files.createTempDirectory("morendo-data");
        Path data = dir.resolve("items.dat");
        Path away = dir.resolve("items.away");
        Files.writeString(data, "(item (n 1))\n");
        Path config = dir.resolve("config.json");
        Files.writeString(
                config,
                """
                {"applications": [{
                  "rulesets": [{"contents": "(deftemplate item (slot n)) (defrule take ?f <- (item (n ?n)) => (printout t \\"take \\" ?n crlf) (retract ?f))"}],
                  "clipsData": [{"url": "%s"}],
                  "minPool": 1, "maxPool": 1, "initialPool": 1, "name": "data"}],
                 "serviceName": "data"}
                """
                        .formatted(data.toString().replace("\\", "/")));
        RuleService service = RuleServiceImpl.createInstance(config.toString());
        try {
            service.initialize();
            assertEquals("2 take 1", request(service, null));
            RuleApplication app = app(service);
            EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
            ctx.executeRules();
            Files.move(data, away);
            ctx.close();
            Files.move(away, data);
            assertEquals("2 take 1", request(service, null), "the file is back");
        } finally {
            service.close();
            Files.deleteIfExists(data);
            Files.deleteIfExists(away);
            Files.deleteIfExists(config);
            Files.deleteIfExists(dir);
        }
    }

    /** A request that runs CLIPS text and answers what it printed and the facts it leaves. */
    static String run(RuleService service, String clips) throws Exception {
        RuleApplication app = app(service);
        EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
        assertNotNull(ctx);
        StringWriter out = new StringWriter();
        ctx.getRuleEngine().addPrintWriter("request", out);
        try {
            load(ctx.getRuleEngine(), clips);
        } finally {
            ctx.getRuleEngine().removePrintWriter("request");
        }
        ctx.close();
        return out.toString().strip().replace(System.lineSeparator(), "|");
    }

    // ---- Bugs-03 8.1: no rule fires while a request's facts go

    @Test
    public void aRestoreFiresNoRules() throws Exception {
        RuleService service =
                service(
                        """
                        (deftemplate order (slot id))
                        (deftemplate paid (slot id))
                        (deftemplate alert (slot id))
                        (deftemplate base (slot n))
                        (assert (base (n 1)))
                        (defrule unpaid (declare (no-agenda true)) (order (id ?i))
                          (not (paid (id ?i))) => (assert (alert (id ?i))))
                        (defrule undo (base (n ?n)) (order (id ?i))
                          => (printout t "do " ?i crlf) <<= (printout t "undo " ?i crlf))
                        """);
        try {
            String order = "(assert (paid (id 7)))\n(assert (order (id 7)))\n(fire)\n";
            assertEquals("do 7", run(service, order));
            assertEquals(
                    "f-1 (_initialFact)|f-2 (base (n 1) )|for a total of 2",
                    run(service, "(fire)\n(facts)\n"));
            // the same after a request that changed the ruleset's fact
            assertEquals("do 7|undo 7", run(service, order + "(retract 2)\n(fire)\n"));
            assertEquals("for a total of 0", run(service, "(facts alert)\n(fire)\n"));
        } finally {
            service.close();
        }
    }

    // ---- Bugs-03 8.11: an application with a cube

    @Test
    public void aRestoreKeepsTheCube() throws Exception {
        RuleService service =
                service(
                        """
                        (deftemplate sale (slot region) (slot amount))
                        (deftemplate ask (slot region))
                        (defcube S <- (sale (region ?r) (amount ?a)) (dimension Region ?r)
                          (Total (sum ?a)))
                        (assert (sale (region east) (amount 10)))
                        (defrule total (ask (region ?r)) (cubequery (S (Region ?r) (Total ?t)))
                          => (printout t ?t crlf))
                        """);
        try {
            String sale = "(assert (sale (region east) (amount 5)))\n";
            String ask = "(assert (ask (region east)))\n(fire)\n";
            assertEquals("15", run(service, sale + ask));
            assertEquals("10", run(service, ask));
            // the same when the request retracts the ruleset's fact
            assertEquals(
                    "5",
                    run(
                            service,
                            "(do-for-all-facts ((?s sale)) TRUE (retract ?s))\n" + sale + ask));
            assertEquals("10", run(service, ask));
            assertEquals("15", run(service, sale + ask));
        } finally {
            service.close();
        }
    }

    // ---- Bugs-03 8.3: a reused engine fires as a fresh one does

    /** Runs the request four times, the last two after requests that change the initial data. */
    private static void sameEveryTime(String rules, String change, String request, String expected)
            throws Exception {
        RuleService service = service(rules);
        try {
            assertEquals(expected, run(service, request), "a fresh engine");
            assertEquals(expected, run(service, request), "a reused engine");
            run(service, change);
            assertEquals(expected, run(service, request), "after a change of the initial data");
            run(service, change + request);
            assertEquals(expected, run(service, request), "after a change and a request");
        } finally {
            service.close();
        }
    }

    @Test
    public void aReusedEngineFiresInTheSameOrder() throws Exception {
        String rules =
                """
                (deftemplate item (slot n) (multislot tags))
                (deftemplate more (slot n))
                (defrule r1 (item (n ?n)) => (printout t "r1-" ?n " "))
                (defrule r2 (item (n ?n)) => (printout t "r2-" ?n " "))
                (defrule r3 (item (n ?n) (tags $? ?t $?)) => (printout t "r3-" ?n ?t " "))
                (assert (item (n 1) (tags a b)))
                (assert (item (n 2) (tags c)))
                (assert (item (n 3)))
                (modify 2 (n 4))
                (defrule late (item (n ?n)) (not (more)) => (printout t "late-" ?n " "))
                """;
        String change = "(retract 3)\n(assert (more (n 1)))\n";
        String order = "late-4 late-3 late-2 r1-4 r2-4 r3-4a r3-4b r1-3 r2-3 r1-2 r2-2 r3-2c";
        sameEveryTime(rules, change, "(fire)\n", order);
        // a match that goes and comes back in the request keeps its place
        sameEveryTime(
                rules,
                change,
                "(bind ?m (assert (more (n 1))))\n(retract ?m)\n(fire 1)\n",
                "late-4");
        // the request's facts come first, whatever the engine did before
        sameEveryTime(
                rules,
                change,
                "(assert (more (n 1)))\n(assert (item (n 9)))\n(fire 3)\n",
                "r1-9 r2-9 r1-4");
    }

    @Test
    public void aReusedEngineDoesNotFireAgainWhatFiredAtLoad() throws Exception {
        sameEveryTime(
                """
                (deftemplate item (slot n))
                (deftemplate done (slot n))
                (assert (item (n 1)))
                (defrule ran (item (n ?n)) => (printout t "ran " ?n crlf) (assert (done (n ?n))))
                (fire)
                """,
                "(retract 2)\n",
                "(fire)\n(assert (item (n 2)))\n(fire)\n",
                "ran 2");
    }

    @Test
    public void aReusedEngineHasTheSameFocus() throws Exception {
        sameEveryTime(
                """
                (deftemplate item (slot n))
                (defrule last (item (n ?n)) => (printout t "main" crlf))
                (defmodule CHECK)
                (defrule first (declare (auto-focus true)) (item (n ?n))
                  => (printout t "check" crlf))
                (defmodule OTHER)
                (set-focus MAIN)
                (assert (item (n 1)))
                """,
                "(retract 2)\n(set-focus OTHER)\n",
                "(fire)\n",
                "check|main");
    }

    @Test
    public void modificationActionsARequestLeftAreDropped() throws Exception {
        RuleService service =
                service(
                        """
                        (deftemplate order (slot id))
                        (defrule undo (order (id ?i))
                          => (printout t "do " ?i crlf) <<= (printout t "undo " ?i crlf))
                        """);
        try {
            assertEquals(
                    "do 7",
                    run(service, "(bind ?o (assert (order (id 7))))\n(fire)\n(retract ?o)\n"));
            assertEquals("", run(service, "(fire)\n"));
        } finally {
            service.close();
        }
    }

    // ---- Bugs-03 8.4: in a servlet container the system class loader has no Morendo

    /** As in a container: the JUnit launcher keeps the tests' class path in a loader of its own. */
    @Test
    public void aFunctionPackageLoadsInAWebApplication() throws Exception {
        Path dir = Files.createTempDirectory("morendo-function");
        Path source = dir.resolve("morendotest/Twice.java");
        Files.createDirectories(source.getParent());
        Files.writeString(
                source,
                """
                package morendotest;
                import org.morendo.rete.*;
                public class Twice implements Function {
                    public String getName() { return "twice"; }
                    public ValueType getReturnType() { return ValueType.OBJECT; }
                    public Class<?>[] getParameter() { return new Class<?>[] {ValueParam.class}; }
                    public String toPPString(Parameter[] params, int indents) { return "(twice)"; }
                    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
                        Number n = (Number) params[0].getValue(engine, ValueType.OBJECT);
                        DefaultReturnVector answer = new DefaultReturnVector();
                        answer.addReturnValue(
                            new DefaultReturnValue(ValueType.OBJECT, 2 * n.longValue()));
                        return answer;
                    }
                }
                """);
        Path core = Path.of(Rete.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        assertEquals(
                0,
                javax.tools.ToolProvider.getSystemJavaCompiler()
                        .run(
                                null,
                                null,
                                null,
                                "-proc:none",
                                "-cp",
                                core.toString(),
                                source.toString()));
        Path config = dir.resolve("config.json");
        Files.writeString(
                config,
                """
                {"applications": [{
                  "functionGroups": [{"classNames": ["morendotest.Twice"], "url": "%s"}],
                  "rulesets": [{"contents": "(defrule r => (printout t (twice 21) crlf))"}],
                  "minPool": 1, "maxPool": 1, "initialPool": 1, "name": "twice"}],
                 "serviceName": "twice"}
                """
                        .formatted(dir.toUri().toString()));
        RuleService service = RuleServiceImpl.createInstance(config.toString());
        try {
            service.initialize();
            assertEquals("1 42", request(service, null));
        } finally {
            service.close();
            try (java.util.stream.Stream<Path> files = Files.walk(dir)) {
                for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(file);
                }
            }
        }
    }

    // ---- Bugs-03 8.5: the globals and variables a request leaves

    @Test
    public void theNextRequestSeesNoValuesOfTheLast() throws Exception {
        RuleService service =
                service(
                        """
                        (defglobal ?*limit* = 10 ?*list* = (create$ a b))
                        (bind ?*limit* 20)
                        (bind ?top 1)
                        """);
        try {
            RuleApplication app = app(service);
            EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
            Rete engine = ctx.getRuleEngine();
            AtomicInteger closed = new AtomicInteger();
            engine.declareDefglobal("*limit*", 99);
            engine.declareDefglobal("*more*", 1);
            engine.addResource(closed::incrementAndGet);
            load(
                    engine,
                    "(bind ?customer 1) (bind ?top 2) (defglobal ?*list* = 5) (bind ?*limit* 98)");
            ctx.close();
            assertEquals(1, closed.get(), "what the request opened");
            ctx = service.getEngine(app.getName(), app.getVersion());
            assertSame(engine, ctx.getRuleEngine());
            // the values of the application, the one its ruleset bound included
            assertEquals(
                    "20 1 (a b)", eval(engine, "(printout t ?*limit* \" \" ?top \" \" ?*list*)"));
            assertNull(engine.getDefglobalValue("*more*"));
            assertNull(engine.getDefglobalValue("customer"));
            load(engine, "(reset)");
            assertEquals("10 (a b)", eval(engine, "(printout t ?*limit* \" \" ?*list*)"));
            ctx.close();
            assertEquals(1, closed.get());
        } finally {
            service.close();
        }
    }

    private static String eval(Rete engine, String clips) {
        StringWriter out = new StringWriter();
        engine.addPrintWriter("eval", out);
        try {
            load(engine, clips);
        } finally {
            engine.removePrintWriter("eval");
        }
        return out.toString().strip();
    }

    // ---- Bugs-03 8.12: the settings a request leaves

    @Test
    public void theSettingsOfARequestEndWithIt(@TempDir Path dir) throws Exception {
        RuleService service =
                service(
                        """
                        (deftemplate item (slot n))
                        (defrule r (item (n ?n)) => (printout t "r" ?n crlf))
                        (assert (item (n 1)))
                        (assert (item (n 2)))
                        """);
        try {
            RuleApplication app = app(service);
            EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
            Rete engine = ctx.getRuleEngine();
            ctx.close();
            assertEquals("3 r2|r1", request(service, engine));
            for (int i = 0; i < 2; i++) {
                ctx = service.getEngine(app.getName(), app.getVersion());
                Path file = dir.resolve("out" + i);
                load(
                        engine,
                        "(set-strategy breadth) (watch all) (open \"" + file + "\" log \"w\")");
                load(engine, "(printout log \"line\")");
                ctx.close();
                assertEquals("line", Files.readString(file));
                assertEquals("3 r2|r1", request(service, engine));
            }
        } finally {
            service.close();
        }
    }

    // ---- Bugs-03 8.6: the objects the rulesets asserted were lost in a full restore

    private static final String ACCOUNTS =
            "\"models\": [{\"classList\": [\"woolfel.examples.model.Account\"]}], ";

    @Test
    public void restoreBringsBackTheRulesetsObjects(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("accounts.ser");
        Account account = new Account();
        account.setFirst("ann");
        try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(file))) {
            out.writeObject(new ArrayList<>(List.of(account)));
        }
        RuleService service =
                service(
                        """
                        (deftemplate item (slot n))
                        (assert (item (n 1)))
                        (batch-objects "%s")
                        (assert (item (n 2)))
                        (defrule take ?f <- (item (n ?n)) => (printout t "take " ?n crlf) (retract ?f))
                        (defrule who ?a <- (woolfel.examples.model.Account (first ?x&~"bob"))
                          => (printout t ?x crlf) (modify ?a (first "bob")))
                        """
                                .formatted(file.toString().replace('\\', '/')),
                        ACCOUNTS);
        try {
            String first = request(service, null);
            assertEquals("4 ann|take 2|take 1", first);
            RuleApplication app = app(service);
            EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
            Rete engine = ctx.getRuleEngine();
            assertEquals(1, engine.getObjects().size());
            ctx.close();
            assertEquals(first, request(service, engine));
            assertEquals(first, request(service, engine));
        } finally {
            service.close();
        }
    }

    // ---- Bugs-03 8.7: a slot that came free did not end a waiting check-out

    @Test
    @Timeout(60)
    public void aWaitingRequestGetsTheSlotOfAClosedEngine() throws Exception {
        RuleService service = service(RULES);
        try {
            RuleApplication app = app(service);
            EnginePool pool = service.getEnginePool(app.getName(), app.getVersion());
            EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
            Rete closed = ctx.getRuleEngine();
            AtomicReference<Rete> got = new AtomicReference<>();
            Thread waiter =
                    new Thread(
                            () -> {
                                try {
                                    got.set(pool.checkOut(30_000));
                                } catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                }
                            });
            waiter.start();
            while (waiter.getState() != Thread.State.TIMED_WAITING) {
                Thread.sleep(5);
            }
            long start = System.nanoTime();
            closed.close();
            ctx.close();
            waiter.join();
            assertNotNull(got.get());
            assertNotSame(closed, got.get());
            assertTrue(System.nanoTime() - start < 20_000_000_000L, "before the timeout");
            assertNull(pool.checkOut(0), "the pool's one slot is taken");
            assertNull(pool.checkOut(50));
            pool.checkIn(got.get());
            assertSame(got.get(), pool.checkOut(0));
        } finally {
            service.close();
        }
    }

    @Test
    @Timeout(60)
    public void anApplicationThatDoesNotLoadIsTriedOnceByARequest() throws Exception {
        AtomicInteger tries = new AtomicInteger();
        RuleApplicationImpl app =
                new RuleApplicationImpl() {
                    @Override
                    public synchronized boolean initializeEngine(Rete engine) {
                        tries.incrementAndGet();
                        return false;
                    }
                };
        app.setMaxPool(2);
        EnginePool pool = new EnginePool(app);
        assertNull(pool.checkOut(200));
        assertEquals(1, tries.get());
        assertEquals(0, pool.createdCount());
    }
}
