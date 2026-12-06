/*
 * Copyright 2002-2008 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://jamocha.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.gui;

import org.morendo.messagerouter.MessageEvent;
import org.morendo.rete.Constants;
import org.morendo.rete.ConversionUtils;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.ReturnValue;

import java.util.List;

/**
 * What the GUI's console shows for the engine's events. The output of a command arrives in pieces,
 * cut wherever the console happened to look: each is shown as it is, and a line is ended only
 * before the prompt, when the command did not end it.
 */
public final class ConsoleText {

    private boolean lineStart = true;

    private boolean finished;

    /** The text to show for the next events. */
    public String of(List<MessageEvent> events) {
        StringBuilder text = new StringBuilder();
        for (MessageEvent event : events) {
            append(event, text);
        }
        if (!text.isEmpty()) {
            this.lineStart = text.charAt(text.length() - 1) == '\n';
        }
        if (this.finished && !this.lineStart) {
            text.append(System.lineSeparator());
            this.lineStart = true;
        }
        return text.toString();
    }

    /** True when the events so far ended a command, so a prompt is due; asking resets it. */
    public boolean takeFinished() {
        boolean was = this.finished;
        this.finished = false;
        return was;
    }

    private void append(MessageEvent event, StringBuilder text) {
        Object message = event.getMessage();
        MessageEvent.Type type = event.getType();
        if (type == MessageEvent.Type.PARSE_ERROR
                || type == MessageEvent.Type.ERROR
                || type == MessageEvent.Type.RESULT) {
            this.finished = true;
        }
        if (type == MessageEvent.Type.ERROR && message instanceof Throwable error) {
            // the error's message, as the console shell prints it
            text.append("[ERROR] ").append(errorMessage(error)).append(System.lineSeparator());
        } else if (type == MessageEvent.Type.COMMAND
                || message == null
                || message.equals(Constants.NIL_SYMBOL)) {
            return; // a RESULT may carry no value
        } else if (message instanceof DefaultReturnVector rv) {
            ReturnValue value = rv.getItems().isEmpty() ? null : rv.getItems().get(0);
            if (value == null) {
                return; // a function that answered no value
            }
            if (value.getValue() instanceof Object[] array) {
                text.append(ConversionUtils.formatList(array)).append(System.lineSeparator());
            } else if (value.getValue() instanceof List<?> list) {
                // a query's result
                text.append(ConversionUtils.formatTuples(list)).append(System.lineSeparator());
            } else {
                text.append(message);
            }
        } else {
            text.append(message);
        }
    }

    /** The innermost message of an error, else its class name. */
    private static String errorMessage(Throwable error) {
        String text = null;
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t.getMessage() != null && !t.getMessage().isBlank()) {
                text = t.getMessage();
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return text != null ? text.strip() : error.getClass().getSimpleName();
    }
}
