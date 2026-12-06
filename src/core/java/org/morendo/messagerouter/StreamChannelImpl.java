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

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;

class StreamChannelImpl extends AbstractCommunicationChannel implements StreamChannel {

    private Reader reader;
    private CLIPSParser parser;
    private StreamChannelThread streamChannelThread;

    private class StreamChannelThread extends Thread {

        /** Its own: a thread still reading the input that init() replaced keeps its parser. */
        private final CLIPSParser parser;

        StreamChannelThread(CLIPSParser parser) {
            this.parser = parser;
            setName("morendo-stream-channel");
            setDaemon(true);
        }

        private volatile boolean stopped = false;

        /**
         * Parses one expression, waits until the command thread has run it, then parses the next,
         * as the shell's channel does: a deffunction or template defined earlier in the stream is
         * known when the next expression is parsed, and parsing never overlaps the run. The thread
         * ends with the input (at the end it looped without pause, at full CPU) or when the channel
         * is closed. After an error it goes on behind the broken expression (it used to drop what
         * was buffered, and ran the tail of the expression cut there as a command).
         */
        @Override
        public void run() {
            while (!stopped && router.isRunning()) {
                Object command = null;
                try {
                    command = parser.basicExpr();
                    if (command == null) {
                        return;
                    }
                    router.enqueueCommandAndWait(command, getChannelId());
                } catch (InterruptedException e) {
                    return;
                } catch (ParseException | TokenMgrError e) {
                    router.postMessageEvent(
                            new MessageEvent(MessageEvent.Type.PARSE_ERROR, e, getChannelId()));
                    parser.recover();
                } catch (RuntimeException | StackOverflowError e) {
                    // an error in the parser's actions, a number too large to hold for one,
                    // ended this thread, and with it the channel and the GUI's shell
                    postParseFailure(e);
                    parser.recover();
                }
            }
        }

        private void setStopped() {
            stopped = true;
        }
    }

    public void init(InputStream inputStream) {
        init(new InputStreamReader(inputStream));
    }

    public void init(Reader reader) {
        this.reader = reader;
        streamChannelThread.setStopped();
        this.parser = new CLIPSParser(router.getReteEngine(), reader);
        streamChannelThread = new StreamChannelThread(this.parser);
        streamChannelThread.start();
    }

    void close() {
        streamChannelThread.setStopped();
        try {
            reader.close();
        } catch (IOException e) {
            // TODO Auto-generated catch block
            e.printStackTrace();
        }
    }

    public boolean isAvailable() {
        return false;
    }

    public StreamChannelImpl(String channelId, MessageRouter router, InterestType interest) {
        super(channelId, router, interest);
        this.parser = new CLIPSParser(router.getReteEngine(), (Reader) null);
        streamChannelThread = new StreamChannelThread(this.parser);
    }

    public void executeCommand(String commandString) {
        Object command = null;
        try {
            while ((command = parser.basicExpr()) != null) {
                router.enqueueCommand(command, getChannelId());
            }
        } catch (ParseException | TokenMgrError e) {
            router.postMessageEvent(
                    new MessageEvent(MessageEvent.Type.PARSE_ERROR, e, getChannelId()));
        } catch (RuntimeException | StackOverflowError e) {
            postParseFailure(e);
        }
    }

    private void postParseFailure(Throwable e) {
        router.postMessageEvent(
                new MessageEvent(
                        MessageEvent.Type.PARSE_ERROR,
                        StringChannelImpl.parseFailure(e),
                        getChannelId()));
    }
}
