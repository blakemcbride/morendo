/*
 * Copyright 2006-2008 Jamocha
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
 * @author Nikolaus Koemm
 * @author Peter Lin
 *     <p>Mod returns
 */
public class Mod implements Function {

    /** */
    public static final String MOD = "mod";

    public Mod() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.BIG_DECIMAL;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length != 2) {
            throw new IllegalArgumentException("mod: expected two numbers");
        }
        BigDecimal left = Numbers.of(engine, params[0], getName());
        BigDecimal right = Numbers.of(engine, params[1], getName());
        if (right.signum() == 0) {
            throw new IllegalArgumentException("mod: division by zero");
        }
        // the remainder takes the sign of the dividend, as in CLIPS: (mod -7 3) is -1
        BigDecimal result = left.remainder(right);
        if (left.scale() > 0 || right.scale() > 0) {
            // a float when either number is one: (mod 1 2.5) is 1.0
            result = org.morendo.rete.ConversionUtils.toFloat(result);
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.BIG_DECIMAL, result));
        return ret;
    }

    public String getName() {
        return MOD;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class, ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(mod");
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
            return "(mod (<literal> | <binding>)+)\n"
                    + "Function description:\n"
                    + "\tReturns the remainder of the result of dividing\n"
                    + "\tits first argument by its second argument.";
        }
    }
}
