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

public interface StringChannel extends CommunicationChannel {

    public void executeCommand(String command);

    public void executeCommand(String command, boolean blocked);

    /**
     * Parses the text and executes its expressions one after another, handing every event of each
     * (engine output, result, error, parse error) to the sink as soon as it arrives, on the calling
     * thread. Returns once the last expression's result or error is in. While it runs the engine
     * waits whenever {@link MessageRouter#STREAM_LIMIT} events are not yet handed over, so a
     * command that prints without end runs no faster than the sink takes its output, and memory
     * stays bounded.
     */
    public void executeCommand(String command, java.util.function.Consumer<MessageEvent> sink);
}
