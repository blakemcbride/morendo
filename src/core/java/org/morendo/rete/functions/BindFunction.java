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

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.FunctionParam2;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * @author Peter Lin
 *     <p>BindFunction is responsible for calling the appropriate method in Rete to create the
 *     defglobal.
 */
public class BindFunction implements Function {

    /** */
    public static final String BIND = "bind";

    /** */
    public BindFunction() {
        super();
    }

    /** The value bound, whatever its type. */
    public ValueType getReturnType() {
        return ValueType.OBJECT;
    }

    /**
     * Binds the variable and answers the value, as in CLIPS: {@code (while (neq (bind ?l (readline
     * f)) EOF) ...)} reads a file. (It answered TRUE, and that loop never ended.)
     */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length == 0) {
            throw new IllegalArgumentException("bind: expected a variable");
        }
        Object value;
        if (params.length == 1) {
            // (bind ?x) takes the value away, as in CLIPS: FALSE, or the first value of a global
            value = engine.getWorkingMemory().unbind(params[0].getStringValue());
            return value == null
                    ? result(ValueType.BOOLEAN_OBJECT, Boolean.FALSE)
                    : result(value instanceof Object[] ? ValueType.ARRAY : ValueType.OBJECT, value);
        }
        if (params.length == 2) {
            value = valueOf(engine, params[1]);
        } else {
            // (bind ?l a b c): several values make a list, lists among them are spliced in
            List<Object> values = new ArrayList<>();
            for (int idx = 1; idx < params.length; idx++) {
                Object val = valueOf(engine, params[idx]);
                if (val instanceof Object[] arr) {
                    values.addAll(Arrays.asList(arr));
                } else {
                    values.add(val);
                }
            }
            value = values.toArray();
        }
        engine.setBindingValue(params[0].getStringValue(), value);
        return result(value instanceof Object[] ? ValueType.ARRAY : ValueType.OBJECT, value);
    }

    private static ReturnVector result(ValueType type, Object value) {
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(type, value));
        return ret;
    }

    /**
     * The value of one argument: a literal as written, a call's first result, and a variable's
     * value in the current scope (a pattern variable, a deffunction parameter or a global).
     */
    private static Object valueOf(Rete engine, Parameter param) {
        if (param instanceof ValueParam) {
            return param.getValue();
        } else if (param instanceof FunctionParam2 fp2) {
            fp2.setEngine(engine);
            fp2.lookUpFunction();
            DefaultReturnVector drv = (DefaultReturnVector) fp2.getValue();
            return drv.size() == 0 ? null : drv.firstReturnValue().getValue();
        } else {
            return param.getValue(engine, ValueType.OBJECT);
        }
    }

    public String getName() {
        return BIND;
    }

    /**
     * The function takes 2 parameters. The first is the name of the variable and the second is some
     * value. At the moment, the function does not hand
     */
    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class, ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(bind ?" + params[0].getStringValue());
            for (int idx = 1; idx < params.length; idx++) {
                if (params[idx] instanceof ValueParam) {
                    buf.append(" " + params[idx].getStringValue());
                } else if (params[idx] instanceof FunctionParam2) {
                    FunctionParam2 fp2 = (FunctionParam2) params[idx];
                    buf.append(" " + fp2.toPPString());
                }
            }
            buf.append(" )");
            return buf.toString();
        } else {
            return "(bind ?<variable-name> <expression>*)\n"
                    + "Function description:\n"
                    + "\tBinds the value of the argument <expression> to the \n"
                    + "\tvariable <variable-name>; without one the variable\n"
                    + "\tloses the value bind gave it.";
        }
    }
}
