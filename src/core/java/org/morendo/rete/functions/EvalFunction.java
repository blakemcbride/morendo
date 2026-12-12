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
package org.morendo.rete.functions;

import org.morendo.messagerouter.CLIPSInterpreter;
import org.morendo.parser.clips.CLIPSParser;
import org.morendo.parser.clips.CLIPSParserConstants;
import org.morendo.parser.clips.ParseException;
import org.morendo.parser.clips.ParserUtils;
import org.morendo.parser.clips.Token;
import org.morendo.parser.clips.TokenMgrError;
import org.morendo.rete.BoundParam;
import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ShellBoundParam;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rete.functions.string.StringToFieldFunction;

import java.io.StringReader;

/**
 * @author Sebastian Reinartz
 *     <p>Functional equivalent of (eval "(+ 1 3)") in CLIPS and JESS.
 */
public class EvalFunction implements Function {

    /** */
    public static final String EVAL = "eval";

    /** */
    public EvalFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.OBJECT;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        ReturnVector result = null;
        if (params != null && params.length > 0) {
            Object command = params[0].getValue(engine, ValueType.STRING);
            if (command instanceof Object[] || command instanceof java.util.Collection) {
                // the message was: unexpected ; after [Ljava.lang.Object
                throw new IllegalArgumentException("eval: expected a string, not a list");
            }
            if (command != null) {
                result = eval(engine, command.toString());
            }
        }
        // no expression (eval ""), or one that gave nothing: an empty vector, not null (the
        // caller threw NullPointerException)
        return result != null ? result : new DefaultReturnVector();
    }

    public ReturnVector eval(Rete engine, String command) {
        ReturnVector result = null;
        engine.enterSource("eval");
        try {
            CLIPSParser parser = new CLIPSParser(engine, new StringReader(command));
            CLIPSInterpreter interpreter = new CLIPSInterpreter(engine);
            Object constant = constant(engine, parser);
            if (constant != null) {
                result = new DefaultReturnVector();
                ((DefaultReturnVector) result)
                        .addReturnValue(
                                new DefaultReturnValue(
                                        constant instanceof Object[]
                                                ? ValueType.ARRAY
                                                : ValueType.OBJECT,
                                        constant));
                return result;
            }
            Object expr = null;
            while ((expr = parser.basicExpr()) != null) {
                result = interpreter.executeCommand(expr);
            }
        } catch (ParseException | TokenMgrError e) {
            engine.writeMessage(e.getMessage() + Constants.LINEBREAK, Constants.DEFAULT_OUTPUT);
        } finally {
            engine.leaveSource();
        }
        return result;
    }

    /**
     * The value of a text that is a constant or a variable, as in CLIPS (a constant was "not a
     * recognized command", a variable was printed); null for one that is neither.
     */
    private static Object constant(Rete engine, CLIPSParser parser) {
        Token first = parser.getToken(1);
        Object value;
        switch (first.kind) {
            case CLIPSParserConstants.EOF,
                    CLIPSParserConstants.LBRACE,
                    CLIPSParserConstants.UNEXPECTED_CHARACTER -> {
                return null;
            }
            case CLIPSParserConstants.BIND,
                    CLIPSParserConstants.BIND3,
                    CLIPSParserConstants.BIND4 -> {
                ShellBoundParam variable = new ShellBoundParam();
                variable.setDefglobalName(first.image);
                value = variable.getValue(engine, ValueType.OBJECT);
                if (value == null) {
                    throw new IllegalArgumentException(
                            "eval: the variable " + first.image + " is not bound");
                }
            }
            case CLIPSParserConstants.STRING_LITERAL ->
                    value = ParserUtils.getStringLiteral(first.image);
            default -> value = StringToFieldFunction.word(first.image);
        }
        Token next = parser.getToken(2);
        if (next.kind != CLIPSParserConstants.EOF) {
            throw new IllegalArgumentException(
                    "eval: unexpected " + next.image + " after " + first.image);
        }
        return value;
    }

    public String getName() {
        return EVAL;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(eval");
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
            return "(eval <string expressions>)\n"
                    + "Command description:\n"
                    + "\tEvaluates the content of a string.";
        }
    }
}
