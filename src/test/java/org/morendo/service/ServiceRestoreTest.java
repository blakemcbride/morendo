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
}
