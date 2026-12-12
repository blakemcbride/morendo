/*
 * Copyright 2002-2008 Jamocha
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
 *     <p>Divide will divide one or more numbers and return a Double value
 */
public class Divide implements Function {

    /** */
    public static final String DIVIDE = "divide";

    /** */
    public Divide() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.BIG_DECIMAL;
    }

    /**
     * By default divide uses BigDecimal divide with a precision of 20. this avoids issues with
     * repeating sequences like 1/3
     */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        // as in CLIPS: (/ x) with too few arguments answered something
        org.morendo.rete.functions.Arguments.atLeast(params, 2, "/");
        if (params == null || params.length == 0) {
            throw new IllegalArgumentException("/: expected numbers");
        }
        BigDecimal bdval = Numbers.of(engine, params[0], getName());
        for (int idx = 1; idx < params.length; idx++) {
            BigDecimal bd = Numbers.of(engine, params[idx], getName());
            if (bd.signum() == 0) {
                throw new IllegalArgumentException("/: division by zero");
            }
            bdval = bdval.divide(bd, java.math.MathContext.DECIMAL64);
        }
        // a float, as in CLIPS: (/ 7 2) is 3.5 and (/ 4 2) 2.0 (it used to keep 20 decimals)
        bdval = bdval.stripTrailingZeros();
        if (bdval.scale() < 1) {
            bdval = bdval.setScale(1);
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.BIG_DECIMAL, bdval));
        return ret;
    }

    public String getName() {
        return DIVIDE;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(/");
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
            return "(/ (<literal> | <binding>)+)\n"
                    + "Function description:\n"
                    + "\t Returns the value of the first argument divided by "
                    + "each of the subsequent arguments.";
        }
    }

    @SuppressWarnings("unused")
    private BigDecimal secureDivide(BigDecimal dividend, BigDecimal divisor) {
        try {
            dividend = dividend.divide(divisor);
        } catch (ArithmeticException e) {
            dividend = new BigDecimal(dividend.doubleValue() / divisor.doubleValue());
        }

        return dividend;
    }
}
