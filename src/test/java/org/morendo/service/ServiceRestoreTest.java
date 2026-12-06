package org.morendo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;
import org.morendo.rete.Rete;

import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;

/** A pooled engine is put back as the application made it (Bugs-02 8.1, 8.2). */
public class ServiceRestoreTest {

    /** A service of one application, its rules given as CLIPS text, with a pool of one engine. */
    static RuleService service(String clips) throws Exception {
        Path config = Files.createTempFile("morendo-service", ".json");
        String contents = clips.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
        Files.writeString(
                config,
                """
                {"applications": [{"rulesets": [{"contents": "%s"}],
                  "minPool": 1, "maxPool": 1, "initialPool": 1, "checkoutTimeout": 2000,
                  "name": "restore"}],
                 "serviceName": "restore"}
                """
                        .formatted(contents));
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
}
