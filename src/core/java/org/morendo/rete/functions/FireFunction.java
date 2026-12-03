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
package org.morendo.rete.functions;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;
import org.morendo.rete.exception.ExecuteException;

/**
 * @author Peter Lin
 */
public class FireFunction implements Function {

    /** */
    public static final String FIRE = "fire";

    /** */
    public FireFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.INTEGER_OBJECT;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        int count = 0;
        if (params != null && params.length == 1) {
            // the limit read through the engine: a variable or a call works too
            Object value = params[0].getValue(engine, ValueType.OBJECT);
            int fc;
            try {
                fc =
                        value instanceof Number n
                                ? n.intValue()
                                : new java.math.BigDecimal(String.valueOf(value).trim()).intValue();
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("fire: expected a number, got " + value);
            }
            try {
                count = engine.fire(fc);
            } catch (ExecuteException e) {
                throw new IllegalStateException(e.getMessage(), e);
            }
        } else {
            count = engine.fire();
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        DefaultReturnValue rv =
                new DefaultReturnValue(ValueType.INTEGER_OBJECT, Integer.valueOf(count));
        ret.addReturnValue(rv);
        return ret;
    }

    public String getName() {
        return FIRE;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[0];
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(fire)";
    }
}
