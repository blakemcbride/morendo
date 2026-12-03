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
package org.morendo.rule;

import org.morendo.rete.Constants;
import org.morendo.rete.RuleCompiler;
import org.morendo.rete.compiler.CompilerProvider;
import org.morendo.rete.compiler.ConditionCompiler;

/**
 * @author Peter Lin
 *     <p>ExistCondition for existential quantifier.
 */
public final class ExistCondition extends ObjectCondition {

    /** */

    /** */
    public ExistCondition() {
        super();
    }

    public void addConstraint(Constraint con) {
        this.constraints.add(con);
        if (con instanceof BoundConstraint boundConstraint) {
            (boundConstraint).setBindableConstraint(false);
        }
    }

    public void addConstraint(Constraint con, int position) {
        this.constraints.add(0, con);
        if (con instanceof BoundConstraint boundConstraintValue) {
            (boundConstraintValue).setBindableConstraint(false);
        }
    }

    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        int start = 0;
        String pad = "  ";
        buf.append(pad + "(exists" + Constants.LINEBREAK);
        pad = "    ";
        buf.append(pad + "(" + getTemplateName() + Constants.LINEBREAK);
        for (int idx = start; idx < getConstraints().length; idx++) {
            Constraint cnstr = getConstraints()[idx];
            buf.append("  " + cnstr.toPPString());
        }
        buf.append(pad + ")" + Constants.LINEBREAK);
        pad = "  ";
        buf.append(pad + ")" + Constants.LINEBREAK);
        return buf.toString();
    }

    public ConditionCompiler getCompiler(RuleCompiler ruleCompiler) {
        return CompilerProvider.getInstance(ruleCompiler).existConditionCompiler;
    }

    /** A query has its own join for the element (it used to be compiled as a plain pattern). */
    @Override
    public ConditionCompiler getCompiler(org.morendo.rete.QueryCompiler queryCompiler) {
        return CompilerProvider.getInstance(queryCompiler).existConditionCompiler;
    }

    /** A variable first bound inside the element has no single value: it is not the rule's. */
    @Override
    public boolean bindsVariables() {
        return false;
    }

    public static ExistCondition newExistCondition(ObjectCondition cond) {
        ExistCondition exc = new ExistCondition();
        // through addConstraint, which keeps the variables inside the element (they used to
        // become the rule's, reading whatever row came next)
        for (Constraint c : cond.constraints) {
            exc.addConstraint(c);
        }
        exc.negated = cond.negated;
        exc.nodes = cond.nodes;
        exc.template = cond.template;
        exc.templateName = cond.templateName;
        return exc;
    }
}
