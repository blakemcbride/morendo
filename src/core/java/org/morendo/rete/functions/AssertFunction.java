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

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Deffact;
import org.morendo.rete.Deftemplate;
import org.morendo.rete.Fact;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.RuleFunction;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rete.exception.AssertException;

/**
 * @author Peter Lin
 */
public class AssertFunction implements RuleFunction {

    /** */
    public static final String ASSERT = "assert";

    protected Fact[] triggerFacts = null;

    public ValueType getReturnType() {
        return ValueType.STRING;
    }

    public void setTriggerFacts(Fact[] facts) {
        this.triggerFacts = facts;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        // several facts, as in CLIPS: (assert (a) (b)) gives the last one's id
        String asrt = "false";
        if (params.length > 0 && params[0].getValue() instanceof Deffact) {
            for (Parameter param : params) {
                asrt = assertCompiled(engine, (Deffact) param.getValue());
                if (asrt.startsWith("false")) {
                    break;
                }
            }
        } else {
            engine.beginChange();
            try {
                for (int idx = 0; idx + 1 < params.length; idx += 2) {
                    asrt = assertOne(engine, params[idx], params[idx + 1]);
                    if (asrt.startsWith("false")) {
                        break;
                    }
                }
            } finally {
                engine.endChange();
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        DefaultReturnValue rv = new DefaultReturnValue(ValueType.STRING, asrt);
        ret.addReturnValue(rv);
        return ret;
    }

    /** A fact a rule's actions compiled. */
    private String assertCompiled(Rete engine, Deffact compiled) {
        // the rule's compiled fact is a pattern: every firing asserts a new copy of it
        // (it used to assert the pattern itself, so its id and values were shared)
        Deffact fact = compiled;
        if (!fact.hasBinding()) {
            fact = fact.cloneFact();
        }
        return assertFact(engine, fact);
    }

    /** A fact given as its template's name and its slots. */
    private String assertOne(Rete engine, Parameter name, Parameter slots) {
        Deftemplate tmpl = (Deftemplate) engine.findTemplate(name.getStringValue());
        if (tmpl == null) {
            // an error, as for an unknown slot: it used to be the call's value, which nothing
            // printed and which counted as true
            throw new IllegalArgumentException("Unknown template: " + name.getStringValue());
        }
        return assertFact(engine, (Deffact) tmpl.createFact((Object[]) slots.getValue(), -1));
    }

    private String assertFact(Rete engine, Deffact fact) {
        if (fact.hasBinding()) {
            fact.resolveValues(engine, this.triggerFacts);
            fact = fact.cloneFact();
        }
        try {
            engine.assertFact(fact);
            // a fact id still -1 means the fact was not asserted (a duplicate): "false"
            return fact.getFactId() > 0 ? String.valueOf(fact.getFactId()) : "false";
        } catch (AssertException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    public String getName() {
        return ASSERT;
    }

    /**
     * The expected parameter is a deffact instance. According to CLIPS beginner guide, assert only
     * takes facts and returns the id of the fact. For objects, there's (assert-object ?binding).
     */
    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(assert ");
            for (int idx = 0; idx < params.length; idx++) {
                // the parameter should be a deffact
                Deffact fact = (Deffact) params[idx].getValue();
                buf.append(fact.toPPString());
            }
            buf.append(" )");
            return buf.toString();
        } else {
            return "(assert deffact])";
        }
    }
}
