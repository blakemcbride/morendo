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
 * @author Peter Lin Modified 22/5/21 - DAve Woodman. Returns 1-based index or false if not found
 *     (as CLIPS) args now [string to find] [string to search]
 */
public class StringIndexFunction implements Function {

    /** */
    public static final String STRING_INDEX = "str-index";

    public StringIndexFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.INTEGER_OBJECT;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        int index = -1;
        if (params != null && params.length == 2) {
            String pt =
                    org.morendo.rete.ConversionUtils.printText(
                            params[0].getValue(engine, ValueType.STRING));
            String val =
                    org.morendo.rete.ConversionUtils.printText(
                            params[1].getValue(engine, ValueType.STRING));
            index = val.indexOf(pt);
            if (index >= 0) {
                // the position in characters, not UTF-16 units
                index = val.codePointCount(0, index);
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        if (index == -1) {
            DefaultReturnValue rv = new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, Boolean.FALSE);
            ret.addReturnValue(rv);
        } else {
            DefaultReturnValue rv =
                    new DefaultReturnValue(ValueType.INTEGER_OBJECT, Integer.valueOf(++index));
            ret.addReturnValue(rv);
        }
        return ret;
    }

    public String getName() {
        return STRING_INDEX;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class, ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(str-index [string to find] [string to search]])";
    }
}
