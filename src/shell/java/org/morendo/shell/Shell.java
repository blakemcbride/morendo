/*
 * Copyright 2002-2008 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.shell;

import org.jline.reader.EndOfFileException;
import org.jline.reader.LineReader;
import org.jline.reader.LineReaderBuilder;
import org.jline.reader.UserInterruptException;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;
import org.morendo.messagerouter.MessageEvent;
import org.morendo.messagerouter.MessageRouter;
import org.morendo.messagerouter.StringChannel;
import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnValue;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * The interactive CLIPS shell started by "morendo -shell".
 *
 * <p>Input is read with JLine (line editing, history in ~/.morendo_history; a dumb terminal when
 * the input is a pipe) and collected until the parentheses balance, so a construct such as a
 * defrule can be typed over several lines. Each complete expression goes to the engine through a
 * StringChannel and everything the engine sends back is printed. The shell returns when the input
 * ends (Ctrl-D, or the end of piped input) or when the engine has been closed, which is what (exit)
 * does.
 */
public class Shell {

    public static final String CHANNELNAME = "Shell";

    private static final String CONTINUATION_PROMPT = "... ";

    private final Rete engine;

    private final StringChannel channel;

    public Shell(Rete engine) {
        this.engine = engine;
        MessageRouter router = engine.getMessageRouter();
        channel = router.openChannel(CHANNELNAME);
        router.setCurrentChannelId(channel.getChannelId());
    }

    public void run() {
        System.out.println(Constants.PROJECT_MESSAGE);
        System.out.println(Constants.SHELL_MESSAGE);
        try (Terminal terminal = TerminalBuilder.builder().system(true).dumb(true).build()) {
            Lines reader = lines(terminal);
            // (readline t) and (read t) inside a command take the next line typed here
            engine.setInputSupplier(
                    () -> {
                        try {
                            return reader.readLine("");
                        } catch (UserInterruptException e) {
                            return null;
                        } catch (EndOfFileException e) {
                            String last = e.getPartialLine();
                            return last == null || last.isEmpty() ? null : last;
                        }
                    });
            StringBuilder pending = new StringBuilder();
            while (true) {
                String line;
                try {
                    line =
                            reader.readLine(
                                    pending.length() == 0
                                            ? Constants.SHELL_PROMPT
                                            : CONTINUATION_PROMPT);
                } catch (UserInterruptException e) {
                    // Ctrl-C: drop whatever was typed so far
                    pending.setLength(0);
                    continue;
                } catch (EndOfFileException e) {
                    finish(pending, e.getPartialLine());
                    break;
                }
                pending.append(line).append('\n');
                if (isComplete(pending)) {
                    execute(pending.toString());
                    pending.setLength(0);
                    if (engine.isClosed()) {
                        break;
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("cannot open the terminal: " + e.getMessage());
        }
    }

    /**
     * The input has ended: a last line without a line end is executed too, and an expression the
     * input leaves open is reported. (Both were dropped without a word.)
     */
    private void finish(StringBuilder pending, String last) {
        if (last != null) {
            pending.append(last);
        }
        Input state = stateOf(pending);
        if (state == Input.COMPLETE) {
            execute(pending.toString());
        } else if (state == Input.OPEN) {
            String text = pending.toString().trim().replaceAll("\\s+", " ");
            System.out.println();
            System.out.println(
                    "[ERROR] the input ended inside an expression: "
                            + (text.length() > 60 ? text.substring(0, 60) + "..." : text));
        }
    }

    /** Where the shell's lines come from. */
    private interface Lines {
        /** The next line, after the prompt; EndOfFileException when there is none. */
        String readLine(String prompt);
    }

    /**
     * The lines of a terminal, with JLine's editing and history, or of input that is not one (a
     * pipe or a file), read as they are. JLine's editor is made for typing: it copies its buffer
     * for every character, and a piped line of a megabyte ended the shell with OutOfMemoryError.
     */
    private static Lines lines(Terminal terminal) {
        String type = terminal.getType();
        if (type == null || !type.startsWith(Terminal.TYPE_DUMB)) {
            LineReader editor = lineReader(terminal);
            return editor::readLine;
        }
        BufferedReader input = new BufferedReader(terminal.reader());
        return prompt -> {
            System.out.print(prompt);
            System.out.flush();
            StringBuilder line = new StringBuilder();
            try {
                int c;
                while ((c = input.read()) >= 0) {
                    if (c == '\n') {
                        int last = line.length() - 1;
                        if (last >= 0 && line.charAt(last) == '\r') {
                            line.setLength(last);
                        }
                        return line.toString();
                    }
                    line.append((char) c);
                }
            } catch (IOException e) {
                // the input is gone: as its end
            }
            // a last line with no line end goes with the end of the input, as JLine reports it
            EndOfFileException end = new EndOfFileException();
            if (line.length() > 0) {
                end.partialLine(line.toString());
            }
            throw end;
        };
    }

    /**
     * The shell's line reader: history kept in ~/.morendo_history, and each line taken as typed.
     * History expansion (!n, !!) is off: it took the backslash out of "a\"b", so a string with an
     * escaped quote never ended. CLIPS has no such syntax.
     */
    public static LineReader lineReader(Terminal terminal) {
        return LineReaderBuilder.builder()
                .terminal(terminal)
                .variable(
                        LineReader.HISTORY_FILE,
                        Paths.get(System.getProperty("user.home"), ".morendo_history"))
                .option(LineReader.Option.DISABLE_EVENT_EXPANSION, true)
                .build();
    }

    /**
     * Parses and executes the text, printing each expression's output as it comes and then its
     * result. (It used to print once the command had ended, so a rule loop printing without end
     * showed nothing and ran out of memory.)
     */
    private void execute(String text) {
        try {
            channel.executeCommand(text, this::print);
            // anything that came after the last result
            List<MessageEvent> events = new ArrayList<>();
            channel.fillEventList(events);
            for (MessageEvent event : events) {
                print(event);
            }
        } catch (RuntimeException e) {
            // whatever goes wrong with one command, the shell goes on to the next
            System.out.println("[ERROR] " + errorMessage(e));
        }
        System.out.flush();
    }

    private void print(MessageEvent event) {
        if (event.getType() == MessageEvent.Type.COMMAND) {
            return;
        }
        Object message = event.getMessage();
        if ((event.getType() == MessageEvent.Type.ERROR
                        || event.getType() == MessageEvent.Type.PARSE_ERROR)
                && message instanceof Throwable e) {
            // the message of the error; the Java stack trace only on request
            // (-Dmorendo.stacktrace=true), since it says nothing to someone writing rules
            if (Boolean.getBoolean("morendo.stacktrace")) {
                System.out.println(stackTrace(e).trim());
            }
            System.out.println("[ERROR] " + errorMessage(e));
            return;
        }
        if (message instanceof DefaultReturnVector rv) {
            if (rv.getItems().size() > 0) {
                ReturnValue rval = rv.getItems().get(0);
                if (rval == null) {
                    // a function that answered no value: it used to end the shell (NPE)
                    return;
                }
                // by the value, not its declared type: a LIST result may be a java.util.List,
                // which the Object[] cast turned into a ClassCastException that ended the shell
                if (rval.getValue() instanceof Object[] array) {
                    // as CLIPS: (a "b c" 3), as printout writes a list (it was [a, b c, 3])
                    System.out.println(org.morendo.rete.ConversionUtils.formatList(array));
                } else if (rval.getValue() instanceof java.util.List<?> list) {
                    // query results: a list of fact tuples
                    System.out.println(org.morendo.rete.ConversionUtils.formatTuples(list));
                } else {
                    System.out.print(message.toString());
                }
            }
        } else if (message != null && !message.toString().isEmpty()) {
            System.out.print(message.toString());
        }
    }

    private static boolean isWordCharacter(char c) {
        return Character.isLetterOrDigit(c) || "_$:-.@/!#%,[]{}^`?'".indexOf(c) >= 0;
    }

    /**
     * True when the text holds at least one complete expression: every "(" is closed, ignoring
     * parentheses inside double-quoted strings and after a ";;" comment marker (the grammar's
     * comment token; a single ";" is an ordinary token).
     */
    static boolean isComplete(CharSequence text) {
        return stateOf(text) == Input.COMPLETE;
    }

    /** What the lines typed so far hold: no expression yet, an open one, or complete ones. */
    private enum Input {
        NOTHING,
        OPEN,
        COMPLETE
    }

    private static Input stateOf(CharSequence text) {
        int depth = 0;
        boolean inString = false;
        // strings may be double- or single-quoted
        char quote = '"';
        boolean sawSomething = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    inString = false;
                }
                continue;
            }
            if (c == ';' && i + 1 < text.length() && text.charAt(i + 1) == ';') {
                while (i < text.length() && text.charAt(i) != '\n') {
                    i++;
                }
                continue;
            }
            if (c == '\'' && i > 0 && isWordCharacter(text.charAt(i - 1))) {
                // inside a word, as the grammar reads it: don't
                continue;
            }
            if (c == '"' || c == '\'') {
                inString = true;
                quote = c;
                sawSomething = true;
            } else if (c == '(') {
                depth++;
                sawSomething = true;
            } else if (c == ')') {
                depth--;
            } else if (!Character.isWhitespace(c)) {
                sawSomething = true;
            }
        }
        if (!sawSomething) {
            return Input.NOTHING;
        }
        return !inString && depth <= 0 ? Input.COMPLETE : Input.OPEN;
    }

    /** The innermost message of an error, else its class name. */
    static String errorMessage(Throwable error) {
        String text = null;
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t.getMessage() != null && !t.getMessage().isBlank()) {
                text = t.getMessage();
            }
            if (t.getCause() == t) {
                break;
            }
        }
        if (text == null) {
            Throwable root = error;
            while (root.getCause() != null && root.getCause() != root) {
                root = root.getCause();
            }
            text = root.getClass().getSimpleName();
        }
        return text.strip();
    }

    private static String stackTrace(Throwable exception) {
        StringBuilder res = new StringBuilder();
        for (StackTraceElement element : exception.getStackTrace()) {
            res.append(element).append(System.lineSeparator());
        }
        return res.toString();
    }
}
