/*
 * Copyright 2002-2009 Peter Lin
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
package org.morendo.rete.functions.time;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;

/**
 * @author Peter Lin
 *     <p>Between checks that a time lies strictly between two others.
 */
public class BetweenFunction extends AbstractTimeFunction implements Function {

    /** */
    public static final String BETWEEN = "between";

    /** */
    public BetweenFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    /**
     * The method expects an array of ShellBoundParam. The method will use StringBuilder to resolve
     * the binding and print out 1 binding per line.
     */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        Boolean eval = Boolean.FALSE;
        // the wrong number of arguments answered nothing, or FALSE
        org.morendo.rete.functions.Arguments.exactly(params, 3, getName());
        if (params != null && params.length == 3) {
            Object one = params[0].getValue(engine, ValueType.OBJECT);
            Object two = params[1].getValue(engine, ValueType.OBJECT);
            Object three = params[2].getValue(engine, ValueType.OBJECT);
            long begin = getMillisecondTime(one);
            long end = getMillisecondTime(two);
            long time = getMillisecondTime(three);
            if (begin < time && time < end) {
                eval = Boolean.TRUE;
            }
        }

        DefaultReturnVector ret = new DefaultReturnVector();
        DefaultReturnValue rv = new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, eval);
        ret.addReturnValue(rv);
        return ret;
    }

    public String getName() {
        return BETWEEN;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {Object.class, Object.class, Object.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(between <begin> <end> <time>)\n"
                + " the parameters can be Instant, Date, Calendar or epoch milliseconds.";
    }
}
