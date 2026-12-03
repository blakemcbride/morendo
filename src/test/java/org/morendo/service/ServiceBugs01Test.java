package org.morendo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.morendo.messaging.agent.AgentPerformanceSummary;
import org.morendo.messaging.agent.AgentRegistry;
import org.morendo.rete.Rete;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Queue;

/** Regression tests for the service and messaging defects of Bugs-01 (section 9). */
public class ServiceBugs01Test {

    private static final String RULES =
            """
            (defglobal ?*n* = 0)
            (deftemplate item (slot v))
            (deftemplate go (slot x))
            (defrule count (declare (salience 200)) (item (v ?v)) => (bind ?*n* (+ ?*n* 1)))
            (defrule consume ?f <- (item (v 1)) (go (x 1)) => (retract ?f))
            """;

    /** A one-engine service whose application has the rules above and one item as data. */
    static RuleService service(Path dir) throws Exception {
        Path data = dir.resolve("items.dat");
        Files.writeString(data, "(item (v 1))\n", StandardCharsets.UTF_8);
        Path rules = dir.resolve("rules.clp");
        Files.writeString(rules, RULES, StandardCharsets.UTF_8);
        Path config = dir.resolve("config.json");
        Files.writeString(
                config,
                """
                {
                  "applications": [
                    {
                      "clipsData": [ { "url": "%s" } ],
                      "rulesets": [ { "contents": null, "url": "%s" } ],
                      "minPool": 1, "maxPool": 1, "initialPool": 1,
                      "checkoutTimeout": 5000,
                      "name": "bugs"
                    }
                  ],
                  "serviceName": "bugs01"
                }
                """
                        .formatted(data, rules),
                StandardCharsets.UTF_8);
        RuleService service = RuleServiceImpl.createInstance(config.toString());
        service.initialize();
        return service;
    }

    static Object global(Rete engine) {
        Object value = engine.getDefglobalValue("*n*");
        return value != null ? value : engine.getDefglobalValue("?*n*");
    }

    /** 9.7: every request starts from the application's state, whatever the last one did. */
    @Test
    public void aPooledEngineStartsEveryRequestAfresh(@TempDir Path dir) throws Exception {
        RuleService service = service(dir);
        try {
            RuleApplication app = (RuleApplication) service.getRuleApplications().get(0);
            Rete first = null;
            int baseline = -1;
            for (int request = 0; request < 3; request++) {
                EngineContext ctx = service.getEngine(app.getName(), app.getVersion());
                assertNotNull(ctx, "an engine for request " + request);
                Rete engine = ctx.getRuleEngine();
                if (first == null) {
                    first = engine;
                    baseline = engine.getAllFacts().size();
                }
                assertTrue(first == engine, "one engine in the pool");
                assertEquals(
                        baseline,
                        engine.getAllFacts().size(),
                        "the initial data, request " + request);
                assertEquals(
                        0,
                        new BigDecimal(global(engine).toString()).intValue(),
                        "the global, request " + request);
                if (request == 0) {
                    // retracts the item of the initial data
                    ctx.assertObject(
                            ((org.morendo.rete.Deftemplate) engine.findTemplate("go"))
                                    .createFact(
                                            new Object[] {
                                                new org.morendo.rete.Slot("x", BigDecimal.ONE)
                                            },
                                            engine.nextFactId()),
                            false,
                            false);
                }
                ctx.executeRules();
                assertEquals(
                        1,
                        new BigDecimal(global(engine).toString()).intValue(),
                        "count fired once again, request " + request);
                ctx.close();
                ctx.close(); // 9.10: a second close does nothing
            }
        } finally {
            service.close();
        }
    }

    /** 9.11: the performance summaries keep the last 50 (the PriorityQueue threw). */
    @Test
    public void agentSummariesKeepTheLatestFifty() {
        AgentPerformanceSummary last = null;
        for (int i = 0; i < 60; i++) {
            AgentPerformanceSummary summary = new AgentPerformanceSummary();
            summary.setIPAddress("10.0.0.1");
            summary.setHostname("bugs01");
            summary.setApplication("app");
            summary.setAverageRulesFired(i);
            AgentRegistry.addSummary(summary);
            last = summary;
        }
        Queue<?> queue = new AgentRegistry().getSummary(last);
        assertEquals(50, queue.size());
    }
}
