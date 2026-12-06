/**
 * Copyright 2006-2009 Alexander Wilden, Christoph Emonds, Sebastian Reinartz
 *
 * <p>Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of the License at
 *
 * <p>http://ruleml-dev.sourceforge.net/
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.morendo.messagerouter;

import org.apache.logging.log4j.LogManager;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;

import java.io.InputStream;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * A MessageRouter is responsible for sending messages to the Rete-engine and receive the answers.
 * Possible MessageListeners will be notified of all events that occured.
 *
 * @author Alexander Wilden, Christoph Emonds, Sebastian Reinartz
 */
/**
 * Serializes commands from any number of channels onto one command thread and delivers the engine's
 * messages back to the channels that are interested in them. The command thread is the only thread
 * that touches the engine on behalf of the shell and the GUI, which is what makes a single-threaded
 * Rete instance safe to drive from them.
 */
public final class MessageRouter {

    private final Map<String, CommunicationChannel> idToChannel = new HashMap<>();

    private final Map<String, List<MessageEvent>> idToMessages = new LinkedHashMap<>();

    private volatile String currentChannelId = "";

    private final Rete engine;

    private final BlockingQueue<CommandObject> commandQueue = new LinkedBlockingQueue<>();

    private final CLIPSInterpreter interpreter;

    /** Numbers the channels; channels may be opened from several threads at once. */
    private final java.util.concurrent.atomic.AtomicInteger idCounter =
            new java.util.concurrent.atomic.AtomicInteger();

    private final Thread commandThread;

    /**
     * How many events a streaming channel may have waiting before the command thread stops to let
     * it catch up.
     */
    public static final int STREAM_LIMIT = 10_000;

    /** The channels handing their events on as they come (StringChannel's sink). */
    private final java.util.Set<String> streaming =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * A parsed command waiting to be executed, the channel it came from, and the latch counted down
     * once it has run (null when nobody waits for it).
     */
    public record CommandObject(
            Object command, String channelId, java.util.concurrent.CountDownLatch done) {

        public CommandObject(Object command, String channelId) {
            this(command, channelId, null);
        }
    }

    /** The command thread's stack size in bytes: 256 MB, some 30 times a thread's default. */
    static final long COMMAND_STACK = 256L * 1024 * 1024;

    public MessageRouter(Rete engine) {
        this.engine = engine;
        this.interpreter = new CLIPSInterpreter(engine);
        // a stack of its own, larger than a thread's default: a deffunction recursing 1600
        // levels deep overflowed it (the memory is reserved, and used only as deep as needed)
        this.commandThread =
                Thread.ofPlatform()
                        .name("morendo-router")
                        .daemon(true)
                        .stackSize(COMMAND_STACK)
                        .unstarted(this::runCommands);
        this.commandThread.start();
    }

    private void runCommands() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                CommandObject next = commandQueue.take();
                if (next.command() instanceof EngineTask task) {
                    try {
                        task.step().run();
                    } catch (RuntimeException | Error e) {
                        LogManager.getLogger(MessageRouter.class).error("task failed", e);
                    }
                    continue;
                }
                currentChannelId = next.channelId();
                try {
                    postMessageEvent(
                            new MessageEvent(
                                    MessageEvent.Type.COMMAND, next.command(), currentChannelId));
                    ReturnVector result = interpreter.executeCommand(next.command());
                    postMessageEvent(
                            new MessageEvent(MessageEvent.Type.RESULT, result, currentChannelId));
                } catch (Exception e) {
                    postMessageEvent(
                            new MessageEvent(MessageEvent.Type.ERROR, e, currentChannelId));
                } catch (Error e) {
                    // a lexical error, a stack overflow from deep recursion, ...: report it and
                    // keep the command thread alive, or every later command would wait forever
                    postMessageEvent(
                            new MessageEvent(
                                    MessageEvent.Type.ERROR,
                                    new RuntimeException(e.toString(), e),
                                    currentChannelId));
                } finally {
                    currentChannelId = null;
                    if (next.done() != null) {
                        next.done().countDown();
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Stops the command thread. Called when the engine is closed. */
    /** Whether the command thread still runs: after shutdown no command is executed. */
    public boolean isRunning() {
        return this.commandThread.isAlive() && !this.commandThread.isInterrupted();
    }

    public void shutdown() {
        commandThread.interrupt();
    }

    public Rete getReteEngine() {
        return engine;
    }

    /** Delivers an event to every channel interested in it. May be called from any thread. */
    public void postMessageEvent(MessageEvent event) {
        synchronized (idToChannel) {
            for (CommunicationChannel channel : idToChannel.values()) {
                if (InterestType.ALL.equals(channel.getInterest())
                        // a channel waiting for its command needs the events of it, also one
                        // that takes no interest in any (it waited for ever)
                        || ((InterestType.MINE.equals(channel.getInterest())
                                        || this.streaming.contains(channel.getChannelId()))
                                && channel.getChannelId().equals(event.getChannelId()))) {
                    List<MessageEvent> messageList = idToMessages.get(channel.getChannelId());
                    if (messageList != null) {
                        messageList.add(event);
                    }
                }
            }
        }
        if (Thread.currentThread() == this.commandThread) {
            awaitStreams();
        }
    }

    /** A channel starts handing its events on as they come; see {@link #STREAM_LIMIT}. */
    void startStreaming(String channelId) {
        this.streaming.add(channelId);
    }

    void stopStreaming(String channelId) {
        this.streaming.remove(channelId);
    }

    /**
     * Holds the command thread while a streaming channel has {@link #STREAM_LIMIT} events waiting,
     * until it takes them or stops streaming. Without it a command printing without end outran the
     * shell and filled the heap.
     */
    private void awaitStreams() {
        for (String id : this.streaming) {
            while (this.streaming.contains(id) && pending(id) >= STREAM_LIMIT) {
                try {
                    Thread.sleep(1);
                } catch (InterruptedException e) {
                    // shutting down: let the command finish
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    private int pending(String channelId) {
        synchronized (idToChannel) {
            List<MessageEvent> messages = idToMessages.get(channelId);
            return messages == null ? 0 : messages.size();
        }
    }

    /**
     * The channel whose command the command thread is executing, or null between commands and on
     * any other thread (getCurrentChannelId falls back on a registered channel).
     */
    public String executingChannelId() {
        return Thread.currentThread() == this.commandThread ? this.currentChannelId : null;
    }

    /**
     * Takes the first waiting command of a channel off the queue, or answers null when the channel
     * has none waiting. It does not wait: read-command waited for the queue, which the shell fills
     * only after a command ends, so it hung for ever (and took another channel's command).
     */
    public CommandObject takeCommand(String channelId) {
        for (CommandObject command : this.commandQueue) {
            if (channelId.equals(command.channelId()) && this.commandQueue.remove(command)) {
                if (command.done() != null) {
                    // it will not run: nobody need wait for it any longer
                    command.done().countDown();
                }
                return command;
            }
        }
        return null;
    }

    /**
     * Queues a command and returns once the command thread has run it, or once the router has
     * stopped (it will not run then).
     */
    public void enqueueCommandAndWait(Object command, String channelId)
            throws InterruptedException {
        java.util.concurrent.CountDownLatch done = enqueue(command, channelId);
        while (!done.await(100, java.util.concurrent.TimeUnit.MILLISECONDS)) {
            if (!isRunning()) {
                return;
            }
        }
    }

    /** Java code in the place of a command; it posts no events. */
    private record EngineTask(Runnable step) {}

    /**
     * Runs the step on the command thread, between two commands, and returns at once. This is how
     * another thread reads the engine: nothing changes it in the meantime.
     */
    public void execute(Runnable step) {
        this.commandQueue.add(new CommandObject(new EngineTask(step), ""));
    }

    /** Queues a command; the latch opens once it has run or another command has taken it. */
    java.util.concurrent.CountDownLatch enqueue(Object command, String channelId) {
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        commandQueue.add(new CommandObject(command, channelId, done));
        return done;
    }

    public void enqueueCommand(Object command, String channelId) {
        commandQueue.add(new CommandObject(command, channelId));
    }

    public CommandObject dequeueCommand() {
        return commandQueue.poll();
    }

    public StreamChannel openChannel(String channelName, InputStream inputStream) {
        return openChannel(channelName, inputStream, InterestType.MINE);
    }

    public StreamChannel openChannel(
            String channelName, InputStream inputStream, InterestType interestType) {
        StreamChannel channel =
                new StreamChannelImpl(nextChannelId(channelName), this, interestType);
        // registered first: the events of its first commands were posted to no one
        registerChannel(channel);
        channel.init(inputStream);
        return channel;
    }

    public StreamChannel openChannel(String channelName, Reader reader) {
        return openChannel(channelName, reader, InterestType.MINE);
    }

    public StreamChannel openChannel(String channelName, Reader reader, InterestType interestType) {
        StreamChannel channel =
                new StreamChannelImpl(nextChannelId(channelName), this, interestType);
        registerChannel(channel);
        channel.init(reader);
        return channel;
    }

    public StringChannel openChannel(String channelName) {
        return openChannel(channelName, InterestType.MINE);
    }

    public StringChannel openChannel(String channelName, InterestType interestType) {
        StringChannel channel =
                new StringChannelImpl(nextChannelId(channelName), this, interestType);
        registerChannel(channel);
        return channel;
    }

    public void closeChannel(CommunicationChannel channel) {
        synchronized (idToChannel) {
            idToChannel.remove(channel.getChannelId());
            idToMessages.remove(channel.getChannelId());
            // If it's a StreamChannel, stop the Parser-Thread
            if (channel instanceof StreamChannelImpl) {
                ((StreamChannelImpl) channel).close();
            }
        }
    }

    public void closeChannel(String channelName) {
        CommunicationChannel channel;
        synchronized (idToChannel) {
            channel = idToChannel.get(channelName);
        }
        // closed and unregistered, as closeChannel(channel) does (it was only stopped)
        if (channel != null) {
            closeChannel(channel);
        }
    }

    /**
     * A channel's id: its name and a number no other channel of this router has. The counter was a
     * plain int: two channels opened at once could get one id and receive each other's events.
     */
    private String nextChannelId(String channelName) {
        return channelName + "_" + idCounter.getAndIncrement();
    }

    private void registerChannel(CommunicationChannel channel) {
        synchronized (idToChannel) {
            idToChannel.put(channel.getChannelId(), channel);
            idToMessages.put(channel.getChannelId(), new ArrayList<MessageEvent>());
        }
    }

    void fillMessageList(String channelId, List<MessageEvent> destinationList) {
        synchronized (idToChannel) {
            List<MessageEvent> storedMessages = idToMessages.get(channelId);
            if (storedMessages != null && destinationList != null) {
                destinationList.addAll(storedMessages);
                storedMessages.clear();
            }
        }
    }

    public void setCurrentChannelId(String id) {
        this.currentChannelId = id;
    }

    /** The channel whose command is executing, or the first registered channel when none is. */
    public String getCurrentChannelId() {
        String id = this.currentChannelId;
        if (id == null) {
            synchronized (idToChannel) {
                id = idToMessages.isEmpty() ? "" : idToMessages.keySet().iterator().next();
            }
            this.currentChannelId = id;
        }
        return id;
    }
}
