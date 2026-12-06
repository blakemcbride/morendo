/*
 * Copyright 2002-2008 Peter Lin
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
package org.morendo.rete;

import java.util.List;

// import org.morendo.rete.SlotParam;

public class ParameterUtils {
    /**
     * The method takes a list containing Parameters and converts it to an array of Parameter[]. Do
     * not pass a list with other types
     *
     * @param list
     * @return
     */
    public static Parameter[] convertParameters(java.util.List<?> list) {
        Parameter[] pms = new Parameter[list.size()];
        for (int idx = 0; idx < list.size(); idx++) {
            pms[idx] = (Parameter) list.get(idx);
        }
        return pms;
    }

    /** The function whose value a call's argument list takes in place of the call. */
    public static final String EXPAND = "expand$";

    /**
     * The arguments of a call with each {@code (expand$ <list>)} among them replaced by the list's
     * fields, as CLIPS does: {@code (str-cat (expand$ ?l))} passes the fields of ?l. The array
     * itself when there is none.
     *
     * <p>Every call of a function passes its arguments through here, so here the variables among
     * them take their values and the calls their engine: a function that reads an argument without
     * the engine ({@code getStringValue()}) read an unresolved variable as "".
     */
    public static Parameter[] expandArguments(Rete engine, Parameter[] params) {
        if (params == null) {
            return null;
        }
        boolean any = false;
        for (Parameter param : params) {
            if (param instanceof BoundParam variable && engine != null) {
                variable.resolveBinding(engine);
            } else if (param instanceof FunctionParam2 call && engine != null) {
                call.setEngine(engine);
            }
            if (param instanceof FunctionParam2 call && EXPAND.equals(call.getFunctionName())) {
                any = true;
                break;
            }
        }
        if (!any) {
            return params;
        }
        List<Parameter> expanded = new java.util.ArrayList<>();
        for (Parameter param : params) {
            if (param instanceof FunctionParam2 call && EXPAND.equals(call.getFunctionName())) {
                call.setEngine(engine);
                Object value = call.evaluate();
                Object[] fields =
                        value instanceof Object[] list
                                ? list
                                : value instanceof List<?> items
                                        ? items.toArray()
                                        : new Object[] {value};
                for (Object field : fields) {
                    expanded.add(new ValueParam(valueTypeOf(field), field));
                }
            } else {
                expanded.add(param);
            }
        }
        return expanded.toArray(new Parameter[0]);
    }

    /** The type a literal of the value has. */
    private static ValueType valueTypeOf(Object value) {
        if (value instanceof Symbol) {
            return ValueType.SYMBOL;
        } else if (value instanceof String) {
            return ValueType.STRING;
        } else if (value instanceof java.math.BigDecimal) {
            return ValueType.BIG_DECIMAL;
        } else if (value instanceof Boolean) {
            return ValueType.BOOLEAN_OBJECT;
        }
        return ValueType.OBJECT;
    }

    /**
     * slotToParameters is a convienant utility method that converts a list containing parameters
     * and Slots to an array of Parameter[]. The method is used by the parser to handle modify
     * statements.
     *
     * @param list
     * @return
     */
    public static Parameter[] slotToParameters(List<?> list) {
        Parameter[] pms = new Parameter[list.size()];
        for (int idx = 0; idx < list.size(); idx++) {
            if (list.get(idx) instanceof Slot) {
                pms[idx] = new SlotParam((Slot) list.get(idx));
            } else {
                pms[idx] = (Parameter) list.get(idx);
            }
        }
        return pms;
    }
}
