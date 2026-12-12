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

import org.morendo.rete.BaseSlot;
import org.morendo.rete.BoundParam;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Defclass;
import org.morendo.rete.Deffact;
import org.morendo.rete.Fact;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.RuleFunction;
import org.morendo.rete.Slot;
import org.morendo.rete.SlotParam;
import org.morendo.rete.Template;
import org.morendo.rete.ValueType;
import org.morendo.rete.exception.AssertException;

/**
 * @author Peter Lin
 *     <p>ModifyFunction is equivalent to CLIPS modify function.
 */
public class DuplicateFunction implements RuleFunction {

    /** */
    public static final String DUPLICATE = "duplicate";

    protected Fact[] triggerFacts = null;

    /** */
    public DuplicateFunction() {
        super();
    }

    public void setTriggerFacts(Fact[] facts) {
        this.triggerFacts = facts;
    }

    public ValueType getReturnType() {
        return ValueType.RETURN_VOID;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        Boolean exec = Boolean.FALSE;
        if (params != null && params.length >= 2) {
            // the fact a variable holds, or an index: (duplicate 3 (a 1))
            Deffact fact =
                    params[0] instanceof BoundParam bp ? (Deffact) bp.getFactAddress(engine) : null;
            try {
                if (fact == null) {
                    // at the shell the variable holds the id the assert returned
                    // or, in a deffunction, the fact a rule passed: any form FactLookup knows
                    fact = (Deffact) FactLookup.find(engine, params[0]);
                } else {
                    // a modify earlier in the actions replaced the matched fact: copy the one
                    // in working memory now (copying the old values re-activated the rule)
                    fact = engine.currentFact(fact) instanceof Deffact live ? live : null;
                }
                if (fact != null && fact.getObjectInstance() == null) {
                    // first retract the fact
                    Deffact clone = fact.cloneFact();
                    // now modify the fact
                    SlotParam[] sp = new SlotParam[params.length - 1];
                    for (int idx = 0; idx < sp.length; idx++) {
                        Parameter p = params[idx + 1];
                        if (p instanceof SlotParam slotParam) {
                            sp[idx] = slotParam;
                        }
                    }
                    clone.updateSlots(engine, convertToSlots(sp, fact.getDeftemplate()));
                    if (clone.hasBinding()) {
                        clone.resolveValues(engine, this.triggerFacts);
                    }
                    // now assert the fact using the same fact-id
                    engine.assertFact(clone);
                    exec = Boolean.TRUE;
                }
            } catch (AssertException | NumberFormatException e) {
                engine.writeMessage(e.getMessage() + System.lineSeparator());
            }
        }

        DefaultReturnVector rv = new DefaultReturnVector();
        DefaultReturnValue rval = new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, exec);
        rv.addReturnValue(rval);
        return rv;
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rete.Function#getName()
     */
    public String getName() {
        return DUPLICATE;
    }

    /**
     * The current implementation expects 3 parameters in the following sequence:<br>
     * BoundParam SlotParam[] <br>
     * Example: (modify ?boundVariable (slotName value)* )
     */
    public Class<?>[] getParameter() {
        return new Class<?>[] {BoundParam.class, SlotParam[].class};
    }

    /**
     * convert the SlotParam to Slot objects
     *
     * @param params
     * @return
     */
    public BaseSlot[] convertToSlots(Parameter[] params, Template templ) {
        BaseSlot[] slts = new BaseSlot[params.length];
        for (int idx = 0; idx < params.length; idx++) {
            slts[idx] = ((SlotParam) params[idx]).getSlotValue();
            int col = templ.getColumnIndex(slts[idx].getName());
            if (col == -1) {
                // an unknown slot changed slot 0 (the parser's id)
                throw new IllegalArgumentException(
                        "duplicate: template "
                                + templ.getName()
                                + " has no slot named "
                                + slts[idx].getName());
            }
            slts[idx].setId(col);
        }
        return slts;
    }

    protected void updateObject(
            Rete engine, Deffact fact, Defclass defclass, Object instance, Parameter[] parameters) {
        for (int idx = 1; idx < parameters.length; idx++) {
            Parameter p = parameters[idx];
            if (p instanceof SlotParam sp) {
                String field = sp.getSlotValue().getName();
                Object value = sp.getSlotValue().getValue();
                BaseSlot slot = fact.getDeftemplate().getSlot(field);
                if (slot == null) {
                    throw new IllegalArgumentException(
                            "duplicate: template "
                                    + fact.getDeftemplate().getName()
                                    + " has no slot named "
                                    + field);
                }
                defclass.setFieldValue(slot.getId(), instance, value);
            }
        }
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(" + DUPLICATE + " ");
            buf.append(
                    (params[0] instanceof BoundParam fact
                                    ? "?" + fact.getVariableName()
                                    : String.valueOf(params[0].getValue()))
                            + " ");
            for (int idx = 1; idx < params.length; idx++) {
                // the parameter should be a deffact
                SlotParam sp = (SlotParam) params[idx];
                Slot s = sp.getSlotValue();
                if (s.getValue() instanceof BoundParam) {
                    buf.append(
                            "("
                                    + s.getName()
                                    + " ?"
                                    + ((BoundParam) s.getValue()).getVariableName()
                                    + ")");
                } else {
                    buf.append("(" + s.getName() + " " + s.getValue() + ")");
                }
            }
            buf.append(" )");
            return buf.toString();
        } else {
            return "(duplicate [binding] [deffact])\n"
                    + "Function description:\n"
                    + "\tAllows the user to duplicate a deffacts.";
        }
    }
}
