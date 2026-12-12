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
        return ValueType.BIG_DECIMAL;
    }

    public void setTriggerFacts(Fact[] facts) {
        this.triggerFacts = facts;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        // several facts, as in CLIPS: (assert (a) (b)) gives the last one's id
        long id = 0;
        if (params.length > 0 && params[0].getValue() instanceof Deffact) {
            for (Parameter param : params) {
                id = assertCompiled(engine, (Deffact) param.getValue());
                if (id <= 0) {
                    break;
                }
            }
        } else {
            engine.beginChange();
            try {
                for (int idx = 0; idx + 1 < params.length; idx += 2) {
                    id = assertOne(engine, params[idx], params[idx + 1]);
                    if (id <= 0) {
                        break;
                    }
                }
            } finally {
                engine.endChange();
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(factId(id));
        return ret;
    }

    /**
     * What assert, duplicate and modify answer: the fact's id as a number, which retract, modify
     * and the fact functions take, or FALSE when there is no fact (a duplicate of an existing one).
     * It was the id as a string for assert, so (eq ?f 2) was false and a slot given the value held
     * "2", and TRUE for the other two, which left the new fact out of reach.
     */
    static DefaultReturnValue factId(long id) {
        return id > 0
                ? new DefaultReturnValue(ValueType.BIG_DECIMAL, java.math.BigDecimal.valueOf(id))
                : new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, Boolean.FALSE);
    }

    /** A fact a rule's actions compiled. */
    private long assertCompiled(Rete engine, Deffact compiled) {
        // the rule's compiled fact is a pattern: every firing asserts a new copy of it
        // (it used to assert the pattern itself, so its id and values were shared)
        Deffact fact = compiled;
        if (!fact.hasBinding()) {
            fact = fact.cloneFact();
        }
        return assertFact(engine, fact);
    }

    /** A fact given as its template's name and its slots. */
    private long assertOne(Rete engine, Parameter name, Parameter slots) {
        Deftemplate tmpl = (Deftemplate) engine.findTemplate(name.getStringValue());
        if (tmpl == null) {
            // an error, as for an unknown slot: it used to be the call's value, which nothing
            // printed and which counted as true
            throw new IllegalArgumentException("Unknown template: " + name.getStringValue());
        }
        return assertFact(engine, (Deffact) tmpl.createFact((Object[]) slots.getValue(), -1));
    }

    /** The id of the asserted fact, or of the equal fact working memory has already. */
    private long assertFact(Rete engine, Deffact fact) {
        if (fact.hasBinding()) {
            fact.resolveValues(engine, this.triggerFacts);
            fact = fact.cloneFact();
        }
        try {
            engine.assertFact(fact);
            // an equal fact that exists already gave this one its id, as in CLIPS 6.4
            return fact.getFactId();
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
