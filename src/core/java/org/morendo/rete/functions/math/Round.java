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
import java.math.RoundingMode;

/**
 * @author Nikolaus Koemm
 * @author Peter Lin
 *     <p>Round returns the closest int to the argument.
 */
public class Round implements Function {

    /** */
    public static final String ROUND = "round";

    public Round() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.BIG_DECIMAL;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length != 1) {
            throw new IllegalArgumentException(getName() + ": expected one number");
        }
        BigDecimal value = Numbers.of(engine, params[0], getName());
        // the closest integer; exactly between two, toward negative infinity (as CLIPS does,
        // ceil(x - 0.5)); it used to truncate
        BigDecimal result = value.subtract(new BigDecimal("0.5")).setScale(0, RoundingMode.CEILING);
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.BIG_DECIMAL, result));
        return ret;
    }

    public String getName() {
        return ROUND;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length >= 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(round");
            int idx = 0;
            if (params[idx] instanceof BoundParam) {
                BoundParam bp = (BoundParam) params[idx];
                buf.append(" ?" + bp.getVariableName());
            } else if (params[idx] instanceof ValueParam) {
                buf.append(" " + params[idx].getStringValue());
            } else {
                buf.append(" " + params[idx].getStringValue());
            }
            buf.append(")");
            return buf.toString();
        } else {
            return "(round (<literal> | <binding>))\n"
                    + "Function description:\n"
                    + "\tRounds its only argument toward the closest integer.";
        }
    }
}
