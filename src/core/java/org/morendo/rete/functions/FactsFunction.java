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

import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Fact;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;
import org.morendo.rete.util.FactUtils;

import java.util.HashMap;
import java.util.List;

/**
 * @author Peter Lin
 *     <p>Facts function will printout all the facts, not including any initial facts which are
 *     internal to the rule engine.
 */
public class FactsFunction implements Function {

    /** */
    public static final String FACTS = "facts";

    /** */
    public FactsFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.RETURN_VOID;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        // template names, then as in CLIPS a start index, an end index and a most to list
        // ((facts 3) and (facts 2 3) took the numbers for template names and listed nothing)
        HashMap<Object, Object> objects = new HashMap<>();
        long[] range = {Long.MIN_VALUE, Long.MAX_VALUE, Long.MAX_VALUE};
        int numbers = 0;
        if (params != null) {
            for (int idx = 0; idx < params.length; idx++) {
                Object value = params[idx].getValue(engine, ValueType.OBJECT);
                if (value instanceof Number n) {
                    if (numbers == range.length) {
                        throw new IllegalArgumentException(
                                "facts: expected at most a start, an end and a count");
                    }
                    range[numbers++] = n.longValue();
                } else if (numbers > 0) {
                    throw new IllegalArgumentException(
                            "facts: a template name after the indexes: " + value);
                } else {
                    objects.put(String.valueOf(value), null);
                }
            }
        }
        boolean filter = !objects.isEmpty();
        int count = 0;
        List<?> facts = engine.getAllFacts();
        Object[] sorted = FactUtils.sortFacts(facts);
        for (int idx = 0; idx < sorted.length && count < range[2]; idx++) {
            Fact ft = (Fact) sorted[idx];
            if (ft.getFactId() < range[0] || ft.getFactId() > range[1]) {
                continue;
            }
            // the total counts the facts listed (it counted every fact)
            if (!filter || objects.containsKey(ft.getDeftemplate().getName())) {
                engine.writeMessage(ft.toFactString() + Constants.LINEBREAK);
                count++;
            }
        }
        engine.writeMessage(
                "for a total of " + count + Constants.LINEBREAK, Constants.DEFAULT_OUTPUT);
        return new DefaultReturnVector();
    }

    public String getName() {
        return FACTS;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[0];
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(facts)\n"
                + "Function description:\n"
                + "\tPrints all facts except the initial facts.";
    }
}
