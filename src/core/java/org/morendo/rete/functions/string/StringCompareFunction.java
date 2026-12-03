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
package org.morendo.rete.functions.string;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * @author Peter Lin
 */
public class StringCompareFunction implements Function {

    /** */
    public static final String STRING_COMPARE = "str-compare";

    /** */
    public StringCompareFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.INTEGER_OBJECT;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length < 2 || params.length > 3) {
            throw new IllegalArgumentException(getName() + ": expected 2 or 3 arguments");
        }
        String val =
                org.morendo.rete.ConversionUtils.printText(
                        params[0].getValue(engine, ValueType.STRING));
        String val2 =
                org.morendo.rete.ConversionUtils.printText(
                        params[1].getValue(engine, ValueType.STRING));
        if (params.length == 3) {
            // the first n characters only (the length argument was ignored: the call answered
            // -1 whatever the text)
            int n = Texts.index(params[2].getValue(engine, ValueType.OBJECT));
            val = Texts.prefix(val, n);
            val2 = Texts.prefix(val2, n);
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(
                new DefaultReturnValue(
                        ValueType.INTEGER_OBJECT, Integer.valueOf(val.compareTo(val2))));
        return ret;
    }

    public String getName() {
        return STRING_COMPARE;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class, ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(str-compare [string] [string])";
    }
}
