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
package org.morendo.rete.functions.math;

import org.morendo.rete.BoundParam;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

import java.math.BigDecimal;

/**
 * @author Peter Lin
 *     <p>GreaterOrEqual will compare 2 or more numeric values and return true if the (n-1)th value
 *     is greater or equal than the nth.
 */
public class GreaterOrEqual implements Function {

    /** */
    public static final String GREATEROREQUAL = "greaterOrEqual";

    public GreaterOrEqual() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        // as in CLIPS: (>= x) with too few arguments answered something
        org.morendo.rete.functions.Arguments.atLeast(params, 2, ">=");
        // TRUE for one argument, as < and > (it was FALSE)
        Boolean eval = Boolean.TRUE;
        BigDecimal left = null;
        BigDecimal right = null;
        if (params != null) {
            if (params[0] instanceof ValueParam) {
                left = Numbers.of(engine, params[0], getName());
            } else {
                left = Numbers.of(engine, params[0], getName());
            }
            for (int idx = 1; idx < params.length; idx++) {
                if (params[idx] instanceof ValueParam) {
                    right = Numbers.of(engine, params[idx], getName());
                } else {
                    right = Numbers.of(engine, params[idx], getName());
                }
                eval = left.compareTo(right) >= 0;
                if (!eval) {
                    break;
                } else {
                    left = right;
                }
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        DefaultReturnValue rv = new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, eval);
        ret.addReturnValue(rv);
        return ret;
    }

    public String getName() {
        return GREATEROREQUAL;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class, ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(>=");
            for (int idx = 0; idx < params.length; idx++) {
                if (params[idx] instanceof BoundParam) {
                    BoundParam bp = (BoundParam) params[idx];
                    buf.append(" ?" + bp.getVariableName());
                } else if (params[idx] instanceof ValueParam) {
                    buf.append(" " + params[idx].getStringValue());
                } else {
                    buf.append(" " + params[idx].getStringValue());
                }
            }
            buf.append(")");
            return buf.toString();
        } else {
            return "(>= (<literal> | <binding>)+)\n"
                    + "Function description:\n"
                    + "\t Returns the symbol TRUE if for all its arguments, "
                    + "argument \n \t n-1 is greater or equal than argument n";
        }
    }
}
