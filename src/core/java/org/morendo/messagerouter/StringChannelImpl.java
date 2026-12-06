/**
 * Copyright 2006 Alexander Wilden, Christoph Emonds, Sebastian Reinartz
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

import org.morendo.parser.clips.CLIPSParser;
import org.morendo.parser.clips.ParseException;
import org.morendo.parser.clips.TokenMgrError;

import java.io.Reader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public class StringChannelImpl extends AbstractCommunicationChannel implements StringChannel {

    private CLIPSParser parser;

    private List<MessageEvent> alreadyReceived = new LinkedList<>();

    public StringChannelImpl(String channelId, MessageRouter router, InterestType interest) {
        super(channelId, router, interest);
        this.parser = new CLIPSParser(router.getReteEngine(), (Reader) null);
    }

    public void executeCommand(String commandString) {
        executeCommand(commandString, false);
    }

    public void executeCommand(String commandString, boolean blocked) {
        alreadyReceived.clear();
        if (blocked) {
            executeCommand(commandString, alreadyReceived::add);
            return;
        }
        StringReader reader = new StringReader(commandString);
        parser.ReInit(reader);
        Object command = null;
        try {
            while ((command = parser.basicExpr()) != null) {
                router.enqueueCommand(command, getChannelId());
            }
        } catch (ParseException e) {
            router.postMessageEvent(
                    new MessageEvent(MessageEvent.Type.PARSE_ERROR, e, getChannelId()));
        } catch (TokenMgrError e) {
            router.postMessageEvent(
                    new MessageEvent(MessageEvent.Type.PARSE_ERROR, e, getChannelId()));
            parser.ReInit(reader);
        } catch (RuntimeException | StackOverflowError e) {
            // a defect in the parser's actions must not end the caller's thread
            router.postMessageEvent(
                    new MessageEvent(
                            MessageEvent.Type.PARSE_ERROR, parseFailure(e), getChannelId()));
        }
    }

    /** An unexpected error of the parser, as the exception a PARSE_ERROR event carries. */
    static Exception parseFailure(Throwable e) {
        String text = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return new ParseException(text);
    }

    public void executeCommand(String commandString, Consumer<MessageEvent> sink) {
        StringReader reader = new StringReader(commandString);
        parser.ReInit(reader);
        List<MessageEvent> batch = new ArrayList<>();
        // the events used to be kept until the command ended, so a command printing without
        // end filled the heap before anything was shown
        router.startStreaming(getChannelId());
        try {
            Object command;
            while ((command = parser.basicExpr()) != null) {
                CountDownLatch executed = router.enqueue(command, getChannelId());
                // done once this command has run, or when the router has stopped, as after
                // (exit): the command will never run. (The next RESULT was taken for this
                // command's, also that of an earlier one nobody had waited for.)
                boolean done = false;
                int wait = 5;
                while (!done) {
                    // looked at first: what the command posted is there once it is done
                    done = executed.await(wait, TimeUnit.MILLISECONDS) || !router.isRunning();
                    router.fillMessageList(getChannelId(), batch);
                    wait = batch.isEmpty() ? 5 : 0;
                    batch.forEach(sink);
                    batch.clear();
                }
            }
        } catch (ParseException e) {
            sink.accept(new MessageEvent(MessageEvent.Type.PARSE_ERROR, e, getChannelId()));
        } catch (TokenMgrError e) {
            sink.accept(new MessageEvent(MessageEvent.Type.PARSE_ERROR, e, getChannelId()));
            parser.ReInit(reader);
        } catch (RuntimeException | StackOverflowError e) {
            // a defect in the parser's actions (a ClassCastException, ...) used to escape here
            // and end the shell
            sink.accept(
                    new MessageEvent(
                            MessageEvent.Type.PARSE_ERROR, parseFailure(e), getChannelId()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            router.stopStreaming(getChannelId());
        }
    }

    @Override
    public void fillEventList(List<MessageEvent> eventList) {
        eventList.addAll(alreadyReceived);
        super.fillEventList(eventList);
    }
}
