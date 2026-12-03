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

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Module;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * @author Sebastian Reinartz
 */
public class FocusFunction implements Function {

    /** */
    public static final String FOCUS = "focus";

    public FocusFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.OBJECT;
    }

    /**
     * (focus) names the module in focus. (focus A B ...) pushes the modules, the last one first, so
     * A is in focus; fire returns to the module below once A's agenda is empty, as it does after an
     * auto-focus rule. It used to ignore its arguments.
     */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        DefaultReturnVector ret = new DefaultReturnVector();
        if (params == null || params.length == 0) {
            ret.addReturnValue(
                    new DefaultReturnValue(
                            ValueType.SYMBOL,
                            org.morendo.rete.Symbol.of(engine.getCurrentFocus().getModuleName())));
            return ret;
        }
        Module[] mods = new Module[params.length];
        for (int idx = 0; idx < params.length; idx++) {
            String name = params[idx].getValue(engine, ValueType.STRING).toString();
            mods[idx] = engine.getWorkingMemory().findModule(name);
            if (mods[idx] == null) {
                throw new IllegalArgumentException("focus: unknown module " + name);
            }
        }
        for (int idx = mods.length - 1; idx >= 0; idx--) {
            engine.getWorkingMemory().pushFocus(mods[idx]);
        }
        ret.addReturnValue(new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, Boolean.TRUE));
        return ret;
    }

    public String getName() {
        return FOCUS;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(focus [<module>+])";
    }
}
