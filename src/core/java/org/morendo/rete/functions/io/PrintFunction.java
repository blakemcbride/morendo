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
package org.morendo.rete.functions.io;

import org.morendo.rete.BoundParam;
import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Fact;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * @author Peter Lin
 *     <p>PrintFucntion is pretty simple. It can any number of parameters and print it.
 */
public class PrintFunction implements Function {

    /** */
    public static final String PRINTOUT = "printout";

    /** */
    public PrintFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.RETURN_VOID;
    }

    /**
     * The implementation will call Rete.writeMessage(). This means that if multiple output streams
     * are set, the message will be printed to all of them.
     */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        // print out some stuff
        DefaultReturnVector rv = new DefaultReturnVector();
        if (params.length > 0) {
            String output = params[0].getStringValue();
            for (int idx = 1; idx < params.length; idx++) {
                if (params[idx] instanceof BoundParam) {
                    BoundParam bp = (BoundParam) params[idx];
                    Object v = engine.getBinding(bp.getVariableName());
                    if (v != null) {
                        if (v.getClass().isArray()) {
                            // as CLIPS: (a "b c" 3); it printed a b c 3 with a trailing space,
                            // and a bean's primitive array threw ClassCastException
                            engine.writeMessage(
                                    org.morendo.rete.ConversionUtils.formatList(v), output);
                        } else if (v instanceof java.util.List<?> list) {
                            writeList(list, engine, output, false);
                        } else if (control(v) != null) {
                            engine.writeMessage(control(v), output);
                        } else if (v instanceof org.morendo.rete.Fact fact) {
                            // a fact address prints as in CLIPS (it printed Deffact@...)
                            engine.writeMessage("<Fact-" + fact.getFactId() + ">", output);
                        } else {
                            engine.writeMessage(text(v), output);
                        }
                    } else {
                        rv.addReturnValue(
                                new DefaultReturnValue(
                                        ValueType.STRING,
                                        "Error: Variable "
                                                + bp.getVariableName()
                                                + " is not bound"));
                        rv.addReturnValue(
                                new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, Boolean.FALSE));
                    }
                } else {
                    // evaluate once: a nested call may have side effects
                    Object val;
                    if (params[idx] instanceof org.morendo.rete.FunctionParam2 call) {
                        org.morendo.rete.ReturnVector result =
                                (org.morendo.rete.ReturnVector)
                                        call.getValue(engine, ValueType.OBJECT_RETURN);
                        if (result == null || result.size() == 0) {
                            // a call that gave no value writes nothing (it threw
                            // IndexOutOfBoundsException); a Java null writes nil
                            continue;
                        }
                        val = result.firstReturnValue().getValue();
                    } else {
                        val = params[idx].getValue(engine, ValueType.OBJECT);
                    }
                    if (val == null) {
                        engine.writeMessage("nil", output);
                    } else if (control(val) != null) {
                        // the symbol crlf (tab, ...); the string "crlf" prints as it is
                        engine.writeMessage(control(val), output);
                    } else if (val instanceof String string) {
                        engine.writeMessage(string, output);
                    } else if (val.getClass().isArray()) {
                        engine.writeMessage(
                                org.morendo.rete.ConversionUtils.formatList(val), output);
                    } else if (val instanceof java.util.List<?> list) {
                        // a query's results, as from a bound variable (it printed Java's text)
                        writeList(list, engine, output, false);
                    } else if (val instanceof org.morendo.rete.Fact fact) {
                        engine.writeMessage("<Fact-" + fact.getFactId() + ">", output);
                    } else {
                        engine.writeMessage(text(val), output);
                    }
                }
            }
        }
        return rv;
    }

    /**
     * The text of the symbols crlf, tab, vtab and ff, as in CLIPS (tab printed "tab"), or null for
     * any other value.
     */
    private static String control(Object value) {
        if (value instanceof org.morendo.rete.Symbol s) {
            return switch (s.name()) {
                case Constants.CRLF -> Constants.LINEBREAK;
                case "tab" -> "\t";
                case "vtab" -> "\u000B";
                case "ff" -> "\f";
                default -> null;
            };
        }
        return null;
    }

    /** A value as printout writes it: TRUE and FALSE in upper case, as CLIPS and (facts) do. */
    private static String text(Object value) {
        return org.morendo.rete.ConversionUtils.printText(value);
    }

    public void writeArray(Object[] arry, Rete engine, String output, boolean linebreak) {
        for (int idz = 0; idz < arry.length; idz++) {
            Object val = arry[idz];
            if (val instanceof Fact f) {
                engine.writeMessage(f.toFactString() + " ", output);
            } else {
                engine.writeMessage(text(arry[idz]) + " ", output);
            }
            if (linebreak) {
                engine.writeMessage(Constants.LINEBREAK, output);
            }
        }
    }

    public void writeList(java.util.List<?> array, Rete engine, String output, boolean linebreak) {
        for (int i = 0; i < array.size(); i++) {
            Object val = array.get(i);
            if (val instanceof Fact f) {
                engine.writeMessage(f.toFactString() + " ", output);
            } else if (val.getClass().isArray()) {
                writeArray((Object[]) val, engine, output, linebreak);
            } else {
                engine.writeMessage(text(array.get(i)) + " ", output);
            }
            if (linebreak) {
                engine.writeMessage(Constants.LINEBREAK, output);
            }
        }
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rete.Function#getName()
     */
    public String getName() {
        return PRINTOUT;
    }

    /**
     * The implementation returns an array of size 1 with Parameter.class as the only entry. Any
     * function that can take an unlimited number of Parameters should return new Class<?>[]
     * {Parameter.class}. If a function doesn't take any parameters, the method should return null
     * instead.
     */
    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    /** The call as written: strings quoted, crlf and numbers bare, nested calls printed. */
    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(printout ");
            buf.append(params[0].getStringValue());
            for (int idx = 1; idx < params.length; idx++) {
                buf.append(' ');
                if (params[idx] instanceof BoundParam bp) {
                    buf.append('?').append(bp.getVariableName());
                } else if (params[idx] instanceof org.morendo.rete.FunctionParam2 fp) {
                    buf.append(fp.toPPString());
                } else {
                    Object value = params[idx].getValue();
                    if (value instanceof String text) {
                        buf.append(org.morendo.rete.ConversionUtils.quote(text));
                    } else {
                        buf.append(value);
                    }
                }
            }
            buf.append(')');
            return buf.toString();
        } else {
            return "(printout <router> <value>+)";
        }
    }
}
