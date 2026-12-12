/*
 * Copyright 2002-2006 Peter Lin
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
package org.morendo.rete.functions.io;

import org.morendo.parser.clips.CLIPSParser;
import org.morendo.parser.clips.ParseException;
import org.morendo.parser.clips.TokenMgrError;
import org.morendo.rete.BoundParam;
import org.morendo.rete.ClipsSource;
import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.SourceNestingException;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rete.util.IOUtilities;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

/**
 * @author Peter Lin
 *     <p>Functional equivalent of (batch file.clp) in CLIPS and JESS.
 */
public class BatchFunction implements Function {

    /** */
    public static final String BATCH = "batch";

    /** */
    public BatchFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    /**
     * method will attempt to load one or more files. If batch is called without any parameters, the
     * function does nothing and just returns.
     */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        DefaultReturnVector rv = new DefaultReturnVector();
        if (params != null && params.length > 0) {
            for (int idx = 0; idx < params.length; idx++) {
                String input = String.valueOf(params[idx].getValue(engine, ValueType.OBJECT));
                // closed however the parse ends
                try (InputStream inStream = IOUtilities.open(input)) {
                    this.parse(engine, inStream, rv, true);
                } catch (FileNotFoundException e) {
                    // we should report the error
                    rv.addReturnValue(
                            new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, Boolean.FALSE));
                    engine.writeMessage(
                            e.getMessage() + Constants.LINEBREAK, Constants.DEFAULT_OUTPUT);
                } catch (IOException e) {
                    rv.addReturnValue(
                            new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, Boolean.FALSE));
                    engine.writeMessage(
                            e.getMessage() + Constants.LINEBREAK, Constants.DEFAULT_OUTPUT);
                }
            }
        }
        return rv;
    }

    /** The innermost message of an error, else its class name. */
    static String errorMessage(Throwable error) {
        String text = null;
        for (Throwable t = error; t != null && t.getCause() != t; t = t.getCause()) {
            if (t.getMessage() != null && !t.getMessage().isBlank()) {
                text = t.getMessage();
            }
        }
        return text != null ? text.strip() : error.getClass().getSimpleName();
    }

    /** Parses and runs a stream; a runtime error is thrown to the caller (the Java API). */
    public boolean parse(Rete engine, InputStream ins, DefaultReturnVector rv) {
        return parse(engine, ins, rv, false);
    }

    /**
     * Parses and runs a stream. A syntax error is reported and the next expression runs, as in
     * CLIPS (everything after the first one was dropped). With {@code continueOnError} (the batch
     * command) so is a runtime error; otherwise it is thrown.
     *
     * @return whether everything in the stream parsed and ran
     */
    public boolean parse(
            Rete engine, InputStream ins, DefaultReturnVector rv, boolean continueOnError) {
        engine.enterSource("batch");
        try {
            return parseSource(engine, ins, rv, continueOnError);
        } finally {
            engine.leaveSource();
        }
    }

    private boolean parseSource(
            Rete engine, InputStream ins, DefaultReturnVector rv, boolean continueOnError) {
        boolean complete = true;
        CLIPSParser parser = new CLIPSParser(engine, ins);
        // (exit) in the file closes the engine
        while (!engine.isClosed()) {
            Object expr;
            try {
                expr = parser.basicExpr();
            } catch (ParseException | TokenMgrError e) {
                complete = false;
                engine.writeMessage(e.getMessage() + Constants.LINEBREAK, Constants.DEFAULT_OUTPUT);
                parser.recover();
                continue;
            } catch (RuntimeException e) {
                complete = false;
                report(engine, e, continueOnError);
                parser.recover();
                continue;
            }
            if (expr == null) {
                break;
            }
            // a runtime error ends this expression only: it is reported and the file goes
            // on, as CLIPS does (it used to end the batch with a stack trace)
            try {
                // a rule that does not compile is printed, and the answer was TRUE
                complete &= ClipsSource.execute(engine, expr);
            } catch (RuntimeException e) {
                complete = false;
                report(engine, e, continueOnError);
            }
        }
        if (rv != null) {
            rv.addReturnValue(new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, complete));
        }
        return complete;
    }

    private static void report(Rete engine, RuntimeException e, boolean continueOnError) {
        // a file that loads itself ends at every level, not only the innermost
        if (!continueOnError || engine.isClosed() || e instanceof SourceNestingException) {
            throw e;
        }
        engine.writeMessage(
                "[ERROR] " + errorMessage(e) + Constants.LINEBREAK, Constants.DEFAULT_OUTPUT);
    }

    public String getName() {
        return BATCH;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(batch");
            for (int idx = 0; idx < params.length; idx++) {
                if (params[idx] instanceof BoundParam) {
                    BoundParam bp = (BoundParam) params[idx];
                    buf.append(" ?" + bp.getVariableName());
                } else if (params[idx] instanceof ValueParam) {
                    buf.append(" \"" + params[idx].getStringValue() + "\"");
                }
            }
            buf.append(")");
            return buf.toString();
        } else {
            return "(batch <filename>)\n"
                    + "Command description:\n"
                    + "\tLoads and executes the file <filename>.";
        }
    }
}
