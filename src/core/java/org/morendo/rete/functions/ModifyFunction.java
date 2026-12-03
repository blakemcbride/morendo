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
import org.morendo.rete.exception.RetractException;

import java.lang.reflect.InvocationTargetException;

/**
 * @author Peter Lin
 *     <p>ModifyFunction is equivalent to CLIPS modify function.
 *     <p>Modified by Dave Woodman 21/06/21 to permit (bind ?fred (assert... (modify ?fred ....
 */
public class ModifyFunction implements RuleFunction {

    /** */
    public static final String MODIFY = "modify";

    protected Fact[] triggerFacts = null;

    /** */
    public ModifyFunction() {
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
        Deffact fact = null;
        BoundParam bp = null;
        if (params != null && params.length >= 2) {
            if (params[0].isObjectBinding()) {
                bp = (BoundParam) params[0];
                fact = (Deffact) bp.getFactAddress();
            } else if (params[0] instanceof BoundParam) {
                bp = (BoundParam) params[0];
                fact = (Deffact) bp.getFactAddress();
            }
            try {
                if (fact == null) {
                    // an id, or a fact passed as a value (a deffunction's parameter)
                    fact = (Deffact) FactLookup.find(engine, bp);
                }
                if (fact == null) {
                    throw new RetractException("modify: no such fact");
                }
                if (fact.getObjectInstance() == null) {
                    // an earlier modify in the same actions replaced the fact the rule matched:
                    // work on the one in working memory now
                    if (engine.currentFact(fact) instanceof Deffact liveFact) {
                        fact = liveFact;
                    } else {
                        // the fact was retracted: there is nothing to modify
                        throw new RetractException(
                                "modify: f-" + fact.getFactId() + " does not exist");
                    }
                    // the new values go into a copy with the same id, so the retracted fact
                    // keeps the values the firing rule matched and its variables still read.
                    // They are computed before the retract: a slot expression that fails
                    // leaves the fact in place
                    Deffact updated = fact.copyForModify();
                    SlotParam[] sp = new SlotParam[params.length - 1];
                    for (int idx = 0; idx < sp.length; idx++) {
                        Parameter p = params[idx + 1];
                        if (p instanceof SlotParam slotParam) {
                            sp[idx] = slotParam;
                        }
                    }
                    updated.updateSlots(engine, convertToSlots(sp, updated.getDeftemplate()));
                    if (updated.hasBinding()) {
                        updated.resolveValues(engine, this.triggerFacts);
                        updated = updated.cloneFact();
                    }
                    // as in CLIPS, a modify that leaves every slot as it was changes nothing: the
                    // fact is not retracted and asserted again, so no rule is activated again
                    // (a rule that modified a fact to the values it had used to loop forever)
                    if (!updated.slotEquals(fact)) {
                        engine.retractFact(fact);
                        // now assert the fact using the same fact-id
                        engine.assertFact(updated);
                    }
                    exec = Boolean.TRUE;
                } else {
                    Object instance = fact.getObjectInstance();
                    // first we remove the engine as a listener
                    Defclass dc = engine.findDeclassByTemplate(fact.getDeftemplate().getName());
                    try {
                        // a bean that is not listened to has no listener methods
                        boolean bean = dc.isJavaBean() && dc.getRemoveListenerMethod() != null;
                        if (bean) {
                            dc.getRemoveListenerMethod().invoke(instance, new Object[] {engine});
                        }
                        this.updateObject(engine, fact, dc, instance, params);
                        if (bean) {
                            dc.getAddListenerMethod().invoke(instance, new Object[] {engine});
                        }
                        engine.modifyObject(instance);
                        exec = Boolean.TRUE;
                    } catch (IllegalArgumentException
                            | IllegalAccessException
                            | InvocationTargetException e) {
                    }
                }
            } catch (RetractException | AssertException | NumberFormatException e) {
                engine.writeMessage(e.getMessage());
            }
        }

        DefaultReturnVector rv = new DefaultReturnVector();
        DefaultReturnValue rval = new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, exec);
        rv.addReturnValue(rval);
        return rv;
    }

    /*
     * (non-Javadoc)
     *
     * @see woolfel.engine.rete.Function#getName()
     */
    public String getName() {
        return MODIFY;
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
            if (col != -1) {
                slts[idx].setId(col);
            }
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
                // we need to check if the value is a boundparam
                if (value instanceof BoundParam) {
                    value =
                            ((BoundParam) value)
                                    .getValue(engine, ((BoundParam) value).getValueType());
                }
                int col = fact.getDeftemplate().getSlot(field).getId();
                // a bean property takes a symbol as its name
                defclass.setFieldValue(col, instance, org.morendo.rete.Symbol.toJava(value));
            }
        }
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(modify ");
            buf.append("?" + ((BoundParam) params[0]).getVariableName() + " ");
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
            return "(modify [binding] [deffact])\n"
                    + "Function description:\n"
                    + "\tAllows the user to modify template facts on the fact-list.";
        }
    }
}
