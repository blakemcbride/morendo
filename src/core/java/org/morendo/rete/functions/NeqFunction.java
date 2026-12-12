/*
 * Copyright 2006-2008 Nikolaus Koemm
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
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * @author Nikolaus Koemm
 */
public class NeqFunction implements Function {

    /** */
    public static final String NEQUAL = "neq";

    /** */
    public NeqFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        // as in CLIPS: (neq x) with too few arguments answered something
        org.morendo.rete.functions.Arguments.atLeast(params, 2, "neq");
        DefaultReturnVector ret = new DefaultReturnVector();
        Boolean neq = Boolean.TRUE;
        if (params != null && params.length > 1) {
            // TRUE when the first argument differs from every other one, as in CLIPS:
            // (neq a b a) is FALSE
            Object first = params[0].getValue(engine, ValueType.OBJECT);
            for (int idx = 1; idx < params.length; idx++) {
                Object right = params[idx].getValue(engine, ValueType.OBJECT);
                if (org.morendo.rete.Evaluate.evaluateEq(first, right)) {
                    neq = Boolean.FALSE;
                    break;
                }
            }
        }
        DefaultReturnValue rv = new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, neq);
        ret.addReturnValue(rv);
        return ret;
    }

    public String getName() {
        return NEQUAL;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(neq (<literal> | <binding>)+)\n"
                + "Function description:\n"
                + "\tCompares a literal value against one or more"
                + "bindings. \n\tIf all of the bindings are equal to the constant value,"
                + "\n\tthe function returns true.";
    }
}
