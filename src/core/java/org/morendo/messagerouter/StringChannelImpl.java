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
import java.util.LinkedList;
import java.util.List;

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
        StringReader reader = new StringReader(commandString);
        List<MessageEvent> commandMessages = blocked ? new LinkedList<MessageEvent>() : null;
        parser.ReInit(reader);
        Object command = null;
        try {
            alreadyReceived.clear();
            while ((command = parser.basicExpr()) != null) {
                router.enqueueCommand(command, getChannelId());
                if (blocked) {
                    try {
                        while (blocked) {
                            router.fillMessageList(getChannelId(), commandMessages);
                            // done once the command's RESULT or ERROR is in, wherever it is in
                            // the list (engine output may come after it), or when the router
                            // has stopped, as after (exit): the command will never run
                            boolean done = !router.isRunning();
                            for (MessageEvent event : commandMessages) {
                                if (event.getType() == MessageEvent.Type.RESULT
                                        || event.getType() == MessageEvent.Type.ERROR) {
                                    done = true;
                                }
                            }
                            if (done) {
                                alreadyReceived.addAll(commandMessages);
                                commandMessages.clear();
                                blocked = false;
                            }
                            if (blocked) {
                                Thread.sleep(10);
                            }
                        }
                    } catch (InterruptedException e) {
                        /* TODO for now we just ignore this case */
                    }
                    blocked = true;
                }
            }
        } catch (ParseException e) {
            router.postMessageEvent(
                    new MessageEvent(MessageEvent.Type.PARSE_ERROR, e, getChannelId()));
        } catch (TokenMgrError e) {
            router.postMessageEvent(
                    new MessageEvent(MessageEvent.Type.PARSE_ERROR, e, getChannelId()));
            parser.ReInit(reader);
        }
    }

    @Override
    public void fillEventList(List<MessageEvent> eventList) {
        eventList.addAll(alreadyReceived);
        super.fillEventList(eventList);
    }
}
