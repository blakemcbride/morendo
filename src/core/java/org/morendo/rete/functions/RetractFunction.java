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
 * Modified by Dave Woodman - 21/6/21 to permit
 * (bind ?fred (assert ....
 * (retract ?Fred)
 *
 *
 */
package org.morendo.rete.functions;

import org.morendo.rete.BoundParam;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Deffact;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;
import org.morendo.rete.exception.RetractException;

import java.math.BigDecimal;

public class RetractFunction implements Function {

    /** */
    public static final String RETRACT = "retract";

    public RetractFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.RETURN_VOID;
    }

    private static void retractAll(Rete engine) {
        java.util.List<org.morendo.rete.Fact> facts = new java.util.ArrayList<>();
        for (org.morendo.rete.Fact fact : engine.getAllFacts()) {
            if (!fact.getDeftemplate().getName().equals(org.morendo.rete.Constants.INITIAL_FACT)) {
                facts.add(fact);
            }
        }
        facts.sort(java.util.Comparator.comparingLong(org.morendo.rete.Fact::getFactId));
        engine.beginChange();
        try {
            for (org.morendo.rete.Fact fact : facts) {
                try {
                    if (fact.getObjectInstance() != null) {
                        engine.retractObject(fact.getObjectInstance());
                    } else {
                        engine.retractFact(fact);
                    }
                } catch (RetractException e) {
                    throw new IllegalStateException("retract *: " + e.getMessage(), e);
                }
            }
        } finally {
            engine.endChange();
        }
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        DefaultReturnVector rv = new DefaultReturnVector();
        if (params != null && params.length >= 1) {
            engine.beginChange();
            try {
                for (int idx = 0; idx < params.length; idx++) {
                    if (params[idx] instanceof BoundParam) {
                        BoundParam bp = (BoundParam) params[idx];
                        Deffact fact = (Deffact) bp.getFactAddress(engine);
                        try {
                            if (fact == null) {
                                // an id, or a fact passed as a value (a deffunction's parameter)
                                fact = (Deffact) FactLookup.find(engine, bp);
                            } else {
                                // a modify earlier in the actions may have replaced the matched
                                // fact; null when it was retracted already
                                fact = (Deffact) engine.currentFact(fact);
                            }
                            if (fact == null) {
                                // no such fact (any more)
                                rv.addReturnValue(
                                        new DefaultReturnValue(
                                                ValueType.BOOLEAN_OBJECT, Boolean.FALSE));
                                continue;
                            }
                            if (fact.getObjectInstance() != null)
                                engine.retractObject(fact.getObjectInstance());
                            else engine.retractFact(fact);
                            DefaultReturnValue rval =
                                    new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, Boolean.TRUE);
                            rv.addReturnValue(rval);
                        } catch (RetractException | NumberFormatException e) {
                            DefaultReturnValue rval =
                                    new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, Boolean.FALSE);
                            rv.addReturnValue(rval);
                        }
                    } else {
                        // an id, or a call giving a fact or an id
                        Object value = params[idx].getValue(engine, ValueType.OBJECT);
                        if (value instanceof org.morendo.rete.Symbol star
                                && star.name().equals("*")) {
                            // (retract *): every fact but the initial fact, which rules opening
                            // with a not need
                            retractAll(engine);
                            rv.addReturnValue(
                                    new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, Boolean.TRUE));
                            continue;
                        }
                        try {
                            if (value instanceof org.morendo.rete.Fact f) {
                                org.morendo.rete.Fact current = engine.currentFact(f);
                                if (current == null) {
                                    throw new RetractException("no such fact");
                                }
                                if (current.getObjectInstance() != null) {
                                    engine.retractObject(current.getObjectInstance());
                                } else {
                                    engine.retractFact(current);
                                }
                            } else {
                                engine.retractById(
                                        value instanceof Number n
                                                ? n.longValue()
                                                : new BigDecimal(String.valueOf(value).trim())
                                                        .longValue());
                            }
                            DefaultReturnValue rval =
                                    new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, Boolean.TRUE);
                            rv.addReturnValue(rval);
                        } catch (RetractException | NumberFormatException e) {
                            DefaultReturnValue rval =
                                    new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, Boolean.FALSE);
                            rv.addReturnValue(rval);
                        }
                    }
                }
            } finally {
                engine.endChange();
            }
        }
        return rv;
    }

    public String getName() {
        return RETRACT;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {BoundParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(retract [?binding|fact-id])\n"
                + "Function description:\n"
                + "\tAllows the user to remove facts from the fact-list.";
    }
}
