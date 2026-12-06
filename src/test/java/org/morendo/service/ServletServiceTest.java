package org.morendo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;

import org.junit.jupiter.api.Test;
import org.morendo.rete.Rete;
import org.morendo.service.servlet.RuleStartupService;

import woolfel.examples.model.Account;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** The servlet variant of the service, in a servlet context that only has the configuration. */
public class ServletServiceTest {

    private static final String CONFIGURATION =
            """
            {"applications": [{
                "models": [{"classList": ["woolfel.examples.model.Account"]}],
                "rulesets": [{"contents": "(deftemplate item (slot n))"}],
                "minPool": 1, "maxPool": 1, "initialPool": 1, "checkoutTimeout": 2000,
                "name": "web", "version": "1"}],
             "serviceName": "web"}
            """;

    private static RuleStartupService service() {
        ServletContext context =
                (ServletContext)
                        Proxy.newProxyInstance(
                                ServletServiceTest.class.getClassLoader(),
                                new Class<?>[] {ServletContext.class},
                                (proxy, method, args) ->
                                        method.getName().equals("getResourceAsStream")
                                                ? new ByteArrayInputStream(
                                                        CONFIGURATION.getBytes(
                                                                StandardCharsets.UTF_8))
                                                : null);
        RuleStartupService service = new RuleStartupService();
        service.contextInitialized(new ServletContextEvent(context));
        return service;
    }

    // ---- Bugs-03 8.10: keepFacts kept the request's facts but not its objects

    @Test
    public void keepFactsKeepsTheObjectsToo() throws Exception {
        RuleStartupService service = service();
        try {
            EngineContext request = service.getEngine("web", "1");
            Rete engine = request.getRuleEngine();
            int before = engine.getAllFacts().size();
            request.assertObject(new Account(), false, true);
            request.asssertObjects(List.of(new Account(), new Account()), false, true);
            request.close();
            // without it they go, as the request's facts do
            request = service.getEngine("web", "1");
            assertSame(engine, request.getRuleEngine());
            assertEquals(0, engine.getObjects().size());
            assertEquals(before, engine.getAllFacts().size());
            request.assertObject(new Account(), false, true);
            request.asssertObjects(List.of(new Account(), new Account()), false, true);
            request.keepFacts();
            request.close();
            request = service.getEngine("web", "1");
            assertSame(engine, request.getRuleEngine());
            assertEquals(3, engine.getObjects().size());
            assertEquals(before + 3, engine.getAllFacts().size());
            request.close();
        } finally {
            service.close();
        }
    }
}
