/*
 * Copyright 2002-2010 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://ruleml-dev.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.messaging;

import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.morendo.rete.Rete;

/**
 * Basic implementation for handling text message to the rule engine. The handler will use
 * Rete.build(String) method to evaluate the text, which means it can do pretty much anything.
 *
 * @author Peter Lin
 */
public class TextHandler implements ContentHandler {

    /** */
    protected Logger log = LogManager.getLogger(TextHandler.class);

    protected String[] types = new String[] {MessageConstants.TEXT_MSG};
    protected Message last = null;

    /** */
    public TextHandler() {
        super();
    }

    public String[] getMessageTypes() {
        return types;
    }

    /** Method only handles text message and uses the batch function */
    public void processMessage(Message msg, Rete engine, MessageClient client) {
        if (msg != last && msg instanceof TextMessage) {
            TextMessage txtmsg = (TextMessage) msg;
            try {
                run(engine, txtmsg.getText());
            } catch (JMSException e) {
                log.info(e.toString(), e);
            }
        }
    }

    /** The router channel the messages' commands go through, for the engine it was opened on. */
    private org.morendo.messagerouter.StringChannel channel;

    private Rete channelEngine;

    /**
     * Runs the text on the engine's router thread, like the shell's input, and waits for it: a Rete
     * is not thread-safe, and calling it from the JMS listener thread raced with the router.
     */
    protected synchronized void run(Rete engine, String text) {
        if (this.channel == null || this.channelEngine != engine) {
            this.channel = engine.getMessageRouter().openChannel("jms-text");
            this.channelEngine = engine;
        }
        this.channel.executeCommand(text, true);
        java.util.List<org.morendo.messagerouter.MessageEvent> events = new java.util.ArrayList<>();
        this.channel.fillEventList(events);
        for (org.morendo.messagerouter.MessageEvent event : events) {
            if (event.getType() == org.morendo.messagerouter.MessageEvent.Type.ERROR
                    || event.getType() == org.morendo.messagerouter.MessageEvent.Type.PARSE_ERROR) {
                log.warn("message command failed: " + event.getMessage());
            }
        }
    }
}
