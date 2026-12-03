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

import org.morendo.rete.BaseSlot;
import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Deftemplate;
import org.morendo.rete.Function;
import org.morendo.rete.Module;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.Template;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * @author Peter Lin
 */
public class DeftemplateFunction implements Function {

    /** */
    public static final String DEFTEMPLATE = "deftemplate";

    public DeftemplateFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    /** Whether two definitions have the same slots, in order, with the same types and defaults. */
    private static boolean sameSlots(Template a, Template b) {
        BaseSlot[] x = a.getAllSlots();
        BaseSlot[] y = b.getAllSlots();
        if (x.length != y.length) {
            return false;
        }
        for (int i = 0; i < x.length; i++) {
            if (x[i].getClass() != y[i].getClass()
                    || !x[i].getName().equals(y[i].getName())
                    || x[i].getValueType() != y[i].getValueType()
                    || !java.util.Objects.deepEquals(
                            x[i].getDefaultValue(), y[i].getDefaultValue())) {
                return false;
            }
        }
        return true;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        Boolean add = Boolean.TRUE;
        if (params.length == 1 && params[0].getValue() instanceof Deftemplate) {
            Deftemplate tpl = (Deftemplate) params[0].getValue();
            Module mod = tpl.checkName(engine);
            if (mod == null) {
                mod = engine.getCurrentFocus();
            }
            Template old =
                    mod.containsTemplate(tpl.getName()) ? mod.getTemplate(tpl.getName()) : null;
            if (old == null) {
                mod.addTemplate(tpl, engine, engine.getWorkingMemory());
            } else if (!sameSlots(old, tpl)) {
                // a new definition replaces the old one, as in CLIPS, unless facts or rules use it
                if (engine.templateInUse(old)) {
                    engine.writeMessage(
                            "Cannot redefine deftemplate "
                                    + tpl.getName()
                                    + " while it is in use."
                                    + Constants.LINEBREAK,
                            Constants.DEFAULT_OUTPUT);
                    add = Boolean.FALSE;
                } else {
                    mod.removeTemplate(old, engine, engine.getWorkingMemory());
                    mod.addTemplate(tpl, engine, engine.getWorkingMemory());
                }
            }
        } else {
            add = Boolean.FALSE;
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        DefaultReturnValue rv = new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, add);
        ret.addReturnValue(rv);
        return ret;
    }

    public String getName() {
        return DEFTEMPLATE;
    }

    /**
     * The expected parameter is a single ValueParam containing a deftemplate instance. The function
     * gets the deftemplate using Parameter.getValue().
     */
    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null) {
            StringBuilder buf = new StringBuilder();
            return buf.toString();
        } else {
            return "(deftemplate name (slot name (type [type]))+?)";
        }
    }
}
