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
package org.morendo.rete.functions;

import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Fact;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;

/**
 * @author Peter Lin
 *     <p>FactIdFunction will lookup a fact by the id and try to print out the string form of the
 *     given fact.
 */
public class FactIdFunction implements Function {

    /** */
    public static final String FACT_ID = "fact-id";

    /** */
    public FactIdFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.RETURN_VOID;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        DefaultReturnVector returnVector = new DefaultReturnVector();
        if (params != null && params.length > 0) {
            for (int idx = 0; idx < params.length; idx++) {
                // a fact (from assert or a fact variable) or a fact id
                Object value = params[idx].getValue(engine, ValueType.OBJECT);
                Fact f;
                if (value instanceof Fact fact) {
                    f = fact;
                } else if (value instanceof Number n) {
                    f = engine.getFactById(n.longValue());
                } else {
                    String text = String.valueOf(value).trim();
                    if (text.startsWith("f-")) {
                        text = text.substring(2);
                    }
                    try {
                        f = engine.getFactById(Long.parseLong(text));
                    } catch (NumberFormatException e) {
                        throw new IllegalArgumentException(
                                "fact-id: expected a fact or a fact id, got " + value);
                    }
                }
                if (f != null) {
                    engine.writeMessage(f.toFactString() + Constants.LINEBREAK);
                    DefaultReturnValue rv = new DefaultReturnValue(ValueType.FACT, f);
                    returnVector.addReturnValue(rv);
                }
            }
        }
        return returnVector;
    }

    public String getName() {
        return FACT_ID;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {long.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(fact-id)\n"
                + "Function description:\n"
                + "\tPrints the string for the fact with the given id.";
    }
}
