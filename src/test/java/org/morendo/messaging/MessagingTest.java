package org.morendo.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.time.Duration;
import java.util.Hashtable;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

import javax.naming.Context;
import javax.naming.spi.InitialContextFactory;

/** The messaging functions against a provider that only counts connections. Bugs-03 7.7. */
public class MessagingTest {

    static final AtomicInteger OPEN = new AtomicInteger();

    static volatile MessageListener listener;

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
                    switch (method.getName()) {
                        case "lookup":
                            return "Factory".equals(args[0])
                                    ? fake(jakarta.jms.TopicConnectionFactory.class)
                                    : fake(jakarta.jms.Topic.class);
                        case "createTopicConnection":
                            OPEN.incrementAndGet();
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
}
