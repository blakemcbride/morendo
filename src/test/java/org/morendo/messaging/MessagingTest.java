package org.morendo.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.jms.JMSException;
import jakarta.jms.MessageListener;
import jakarta.jms.TextMessage;
import jakarta.jms.TopicConnection;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.morendo.messagerouter.MessageRouter;
import org.morendo.rete.Rete;

import java.io.ByteArrayInputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Hashtable;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

import javax.naming.Context;
import javax.naming.spi.InitialContextFactory;

/** The messaging functions against a provider that only counts connections. Bugs-03 7.7. */
public class MessagingTest {

    static final AtomicInteger OPEN = new AtomicInteger();

    static volatile MessageListener listener;

    /** The method of the provider that fails, if any. */
    static volatile String failing;

    static final Queue<String> PUBLISHED = new ConcurrentLinkedQueue<>();

    /** Held while a message is delivered; a connection's close waits for it, as JMS requires. */
    static final ReentrantLock DELIVERY = new ReentrantLock();

    /** Named by the tests as the JNDI initial context factory. */
    public static class Provider implements InitialContextFactory {
        @Override
        public Context getInitialContext(Hashtable<?, ?> environment) {
            return (Context) fake(Context.class);
        }
    }

    /** An object of the interface whose methods answer fakes of what they return. */
    private static Object fake(Class<?> type) {
        return Proxy.newProxyInstance(
                MessagingTest.class.getClassLoader(),
                new Class<?>[] {type},
                (self, method, args) -> {
                    if (method.getName().equals(failing)) {
                        throw new JMSException("refused");
                    }
                    switch (method.getName()) {
                        case "lookup":
                            return "Factory".equals(args[0])
                                    ? fake(jakarta.jms.TopicConnectionFactory.class)
                                    : fake(jakarta.jms.Topic.class);
                        case "createTopicConnection":
                            OPEN.incrementAndGet();
                            break;
                        case "createTextMessage":
                            return text((String) args[0]);
                        case "publish":
                            PUBLISHED.add(((TextMessage) args[0]).getText());
                            break;
                        case "setMessageListener":
                            listener = (MessageListener) args[0];
                            break;
                        case "close":
                            if (type == TopicConnection.class) {
                                DELIVERY.lock();
                                DELIVERY.unlock();
                                OPEN.decrementAndGet();
                            }
                            break;
                        case "hashCode":
                            return System.identityHashCode(self);
                        case "equals":
                            return self == args[0];
                        case "toString":
                            return type.getSimpleName();
                        default:
                            break;
                    }
                    return method.getReturnType().isInterface()
                            ? fake(method.getReturnType())
                            : null;
                });
    }

    private static TextMessage text(String text) {
        return (TextMessage)
                Proxy.newProxyInstance(
                        MessagingTest.class.getClassLoader(),
                        new Class<?>[] {TextMessage.class},
                        (self, method, args) ->
                                switch (method.getName()) {
                                    case "getJMSType" -> MessageConstants.TEXT_MSG;
                                    case "getText" -> text;
                                    default -> null;
                                });
    }

    private static void deliver(String clips) {
        DELIVERY.lock();
        try {
            listener.onMessage(text(clips));
        } finally {
            DELIVERY.unlock();
        }
    }

    private static String run(Rete engine, String clips) {
        StringWriter out = new StringWriter();
        engine.addPrintWriter("test", new PrintWriter(out, true));
        engine.loadRuleset(new ByteArrayInputStream(clips.getBytes(StandardCharsets.UTF_8)));
        return out.toString();
    }

    private static Rete connected(String name) {
        Rete engine = new Rete();
        run(
                engine,
                "(create-message-client \"%s\" \"fake:\" \"Factory\" \"topic\" \"ann\" \"secret\" \"%s\")"
                        .formatted(Provider.class.getName(), name));
        return engine;
    }

    @BeforeEach
    public void reset() {
        OPEN.set(0);
        failing = null;
        PUBLISHED.clear();
        ContentHandlerRegistry.registerHandler(MessageConstants.TEXT_MSG, new TextHandler());
    }

    @Test
    public void theListOfClientsShowsTheUserNotThePassword() {
        Rete engine = connected("bus");
        try {
            String list = run(engine, "(pprint-msg-clients)");
            assertTrue(list.contains("User: ann"), list);
            assertTrue(list.contains("name: bus"), list);
            assertFalse(list.contains("secret"), list);
        } finally {
            engine.close();
        }
    }

    @Test
    public void connectionsCloseWithTheEngineAndWithClear() {
        Rete engine = connected("bus");
        assertEquals(1, OPEN.get());
        run(engine, "(clear)");
        assertEquals(0, OPEN.get(), "after (clear)");
        engine.close();
        assertEquals(0, OPEN.get());

        engine = connected("bus");
        engine.close();
        assertEquals(0, OPEN.get(), "after close()");

        engine = connected("bus");
        run(engine, "(close-message-client \"bus\")");
        assertEquals(0, OPEN.get(), "after close-message-client");
        engine.close();
        assertEquals(0, OPEN.get());
    }

    @Test
    public void aMessageMayClearTheEngine() {
        Rete engine = connected("bus");
        try {
            assertTimeoutPreemptively(
                    Duration.ofSeconds(30),
                    () -> {
                        Thread delivery = new Thread(() -> deliver("(clear)"));
                        delivery.start();
                        delivery.join();
                        while (OPEN.get() > 0) {
                            Thread.sleep(10);
                        }
                    });
        } finally {
            engine.close();
        }
    }

    @Test
    public void messagesLeaveNoChannelOpen() throws Exception {
        Rete one = connected("one");
        MessageListener first = listener;
        Rete two = connected("two");
        MessageListener second = listener;
        try {
            int before = channels(one) + channels(two);
            for (int i = 0; i < 20; i++) {
                first.onMessage(text("(defglobal ?*n* = " + i + ")"));
                second.onMessage(text("(defglobal ?*n* = " + i + ")"));
            }
            assertEquals(before, channels(one) + channels(two));
            assertEquals("19", run(one, "(printout t ?*n*)"));
        } finally {
            one.close();
            two.close();
        }
    }

    private static int channels(Rete engine) throws Exception {
        Field channels = MessageRouter.class.getDeclaredField("idToChannel");
        channels.setAccessible(true);
        return ((Map<?, ?>) channels.get(engine.getMessageRouter())).size();
    }

    // ---- 7.9: the agent functions

    /** The two functions the manual has an agent define. */
    private static String manualsAgent() throws Exception {
        String chapter = Files.readString(Path.of("manual/chapters/embedding.tex"));
        int start = chapter.indexOf("(deffunction refresh-channels");
        return chapter.substring(start, chapter.indexOf("\\end{lstlisting}", start));
    }

    @Test
    public void theManualsAgentAnswersDiscoverAndPing() throws Exception {
        Rete agent = connected("bus");
        MessageListener agentListener = listener;
        Rete console = connected("bus");
        try {
            run(agent, manualsAgent());
            run(console, "(discover-agents \"bus\")");
            assertEquals("(refresh-channels)", PUBLISHED.peek());
            agentListener.onMessage(text(PUBLISHED.remove()));
            // what the agent sent registers it
            String agents = run(console, PUBLISHED.remove() + "(pprint-agents)");
            assertTrue(agents.contains("hostname: node7"), agents);
            assertTrue(agents.contains("Agent Application Version: 1.2"), agents);

            run(console, "(ping-agent \"bus\" \"all\" \"all\" \"all\")");
            agentListener.onMessage(text(PUBLISHED.remove()));
            String status = run(console, PUBLISHED.remove());
            assertTrue(status.contains("Ping response time: "), status);
            assertTrue(status.contains("Hostname: node7"), status);

            run(
                    console,
                    "(unregister-agent \"10.0.0.7\" \"node7\" \"orders\" \"pricing\" \"1.2\")");
            assertEquals("", run(console, "(pprint-agents)"));
        } finally {
            agent.close();
            console.close();
        }
    }

    @Test
    public void everyPerformanceSummaryIsPrinted() {
        Rete engine = new Rete();
        try {
            String printed =
                    run(
                            engine,
                            """
                            (agent-perf-summary "10.0.0.8" "node8" "orders" 11 2 3 4 1000)
                            (agent-perf-summary "10.0.0.8" "node8" "orders" 12 2 3 4 2000)
                            (pprint-agent-perf-summary)
                            """);
            int host = printed.indexOf("Hostname: node8");
            assertTrue(host >= 0, printed);
            assertEquals(host, printed.lastIndexOf("Hostname: node8"), printed);
            assertTrue(printed.indexOf("Ave Response: 11") > host, printed);
            assertTrue(printed.indexOf("Ave Response: 12") > host, printed);
        } finally {
            engine.close();
        }
    }

    // ---- 7.12: a client that cannot connect

    private static String refused(Rete engine, String clips) {
        return assertThrows(IllegalStateException.class, () -> run(engine, clips)).getMessage();
    }

    @Test
    public void aClientThatCannotConnectIsAnError() {
        String create =
                "(create-message-client \"%s\" \"fake:\" \"%s\" \"topic\" \"ann\" \"secret\""
                        + " \"bus\")";
        String provider = Provider.class.getName();
        Rete engine = connected("bus");
        try {
            String out = refused(engine, create.formatted("no.such.Provider", "Factory"));
            assertTrue(out.contains("message client bus cannot connect to fake:"), out);
            assertTrue(out.contains("no.such.Provider"), out);
            out = refused(engine, create.formatted(provider, "Topic"));
            assertTrue(out.contains("Topic is not a TopicConnectionFactory"), out);
            for (String method :
                    new String[] {
                        "createTopicConnection", "createTopicSession", "createSubscriber", "start"
                    }) {
                failing = method;
                out = refused(engine, create.formatted(provider, "Factory"));
                failing = null;
                assertTrue(out.contains("cannot connect to fake:"), method + ": " + out);
                assertTrue(out.contains("refused"), method + ": " + out);
                assertFalse(out.contains("secret"), out);
                assertEquals(1, OPEN.get(), "the client that works stays, and only it: " + method);
            }
            assertEquals("TRUE", run(engine, "(printout t (send-msg \"bus\" \"(facts)\"))"));
            failing = "publish";
            assertEquals("FALSE", run(engine, "(printout t (send-msg \"bus\" \"(facts)\"))"));
            assertEquals("FALSE", run(engine, "(printout t (send-msg \"nobody\" \"(facts)\"))"));
            assertEquals(
                    "FALSE",
                    run(
                            engine,
                            "(defglobal ?*g* = 1) (printout t (send-msg \"*g*\" \"(facts)\"))"));
        } finally {
            failing = null;
            engine.close();
        }
    }
}
