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
 * @author Peter Lin Modified 22/5/21 Dave Woodman- make 1 based as per CLIPS
 */
public class SubStringFunction implements Function {

    /** */
    public static final String SUBSTRING = "sub-string";

    public SubStringFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.STRING;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        String sub = null;
        org.morendo.rete.functions.Arguments.exactly(params, 3, getName());
        if (params != null && params.length == 3) {
            Object begin = params[0].getValue(engine, ValueType.BIG_DECIMAL);
            Object end = params[1].getValue(engine, ValueType.BIG_DECIMAL);
            Object txt = params[2].getValue(engine, ValueType.STRING);
            if (begin instanceof Number b && end instanceof Number e && txt != null) {
                // CLIPS: positions count from 1 and both ends are included; ends outside the
                // text are clamped, and an empty range gives ""
                // in characters, not UTF-16 units, and positions past an int are clamped (an
                // end of 3000000000 wrapped to a negative int and gave "")
                String text = txt.toString();
                int length = text.codePointCount(0, text.length());
                int from = Math.max(Texts.index(b), 1) - 1;
                int to = Math.min(Texts.index(e), length);
                sub =
                        from < to
                                ? text.substring(
                                        text.offsetByCodePoints(0, from),
                                        text.offsetByCodePoints(0, to))
                                : "";
            } else {
                // (sub-string a b "abc") answered nil
                throw new IllegalArgumentException(
                        getName() + ": expected two positions and a text");
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        DefaultReturnValue rv = new DefaultReturnValue(ValueType.STRING, sub);
        ret.addReturnValue(rv);
        return ret;
    }

    public String getName() {
        return SUBSTRING;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class, ValueParam.class, ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(sub-string [begin] [end] [string])";
    }
}
