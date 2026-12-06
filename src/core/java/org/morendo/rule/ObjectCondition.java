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
package org.morendo.rule;

import org.morendo.rete.*;
import org.morendo.rete.compiler.CompilerProvider;
import org.morendo.rete.compiler.ConditionCompiler;

/**
 * @author Peter Lin
 *     <p>ObjectCondition is equivalent to RuleML 0.83 resourceType. ObjectCondition matches on the
 *     fields of an object. The patterns may be simple value comparisons, or joins against other
 *     objects.
 */
public sealed class ObjectCondition extends AbstractCondition
        permits ExistCondition,
                OnlyCondition,
                MultipleCondition,
                TemporalCondition,
                CubeQueryCondition {

    /** */

    // hasNotEqual and hasPredicateJoin determine which kind of joinNode to create
    private boolean hasNotEqual = false;

    private boolean hasPredicateJoin = false;

    /**
     * The constraints only the compiled pattern has, which are not printed: the elements of a
     * sequence of fields; null until the rule compiler prepared the multislot constraints.
     */
    private java.util.Set<Constraint> compiledOnly = null;

    /** */
    public ObjectCondition() {
        super();
    }

    public void addConstraint(Constraint con) {
        this.constraints.add(con);
        if (this.getNegated() && con instanceof BoundConstraint) {
            ((BoundConstraint) con).setBindableConstraint(false);
        }
    }

    public void addConstraint(Constraint con, int position) {
        this.constraints.add(0, con);
        if (this.getNegated() && con instanceof BoundConstraint) {
            ((BoundConstraint) con).setBindableConstraint(false);
        }
    }

    /**
     * Whether the variables first bound in the pattern are the rule's, for later elements and the
     * actions: not for a negated pattern (nor, in the subclasses, inside exists and multiple).
     */
    public boolean bindsVariables() {
        return !this.negated;
    }

    /** Whether the rule compiler has prepared the pattern's multislot constraints. */
    public boolean isMultifieldExpanded() {
        return this.compiledOnly != null;
    }

    /**
     * The constraints with those of the multislot elements, from the rule compiler (see {@link
     * MultifieldConstraint}); the ones in compiledOnly are not printed.
     */
    public void expandConstraints(
            java.util.List<Constraint> all, java.util.Set<Constraint> compiledOnly) {
        this.constraints.clear();
        this.constraints.addAll(all);
        this.compiledOnly = compiledOnly;
    }

    private boolean printed(Constraint c) {
        return this.compiledOnly == null || !this.compiledOnly.contains(c);
    }

    /**
     * TODO - currently we don't need it and it isn't implemented. should finish implementing it.
     */
    public boolean compare(Condition cond) {
        return false;
    }

    /** The current implementation expects the deffact or object binding constriant to be first. */
    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        int start = 0;
        // this is a hack, but it keeps the code simple for spacing
        // default indent for CE is 2 spaces
        String pad = "  ";
        boolean obind = false;
        Constraint cn = this.constraints.isEmpty() ? null : this.constraints.get(0);
        if (cn instanceof BoundConstraint bc) {
            if (bc.getIsObjectBinding()) {
                start = 1;
                buf.append(bc.toFactBindingPPString());
                // since the first Constraint is a fact binding we
                // change the padding to 1 space
                pad = " ";
                obind = true;
            }
        }
        if (this.negated) {
            buf.append(pad + "(not" + Constants.LINEBREAK);
            pad = "    ";
        }
        buf.append(pad + "(" + this.templateName + Constants.LINEBREAK);
        for (int idx = start; idx < this.constraints.size(); idx++) {
            Constraint cnstr = this.constraints.get(idx);
            if (!printed(cnstr)) {
                continue;
            }
            if (this.negated) {
                buf.append("  " + cnstr.toPPString());
            } else {
                buf.append(cnstr.toPPString());
            }
        }
        if (this.negated) {
            buf.append(pad + ")" + Constants.LINEBREAK);
            pad = "  ";
        }
        if (obind && !this.negated) {
            buf.append(pad + " )" + Constants.LINEBREAK);
        } else {
            buf.append(pad + ")" + Constants.LINEBREAK);
        }
        return buf.toString();
    }

    public String toPPString(int tabs) {
        StringBuilder buf = new StringBuilder();
        int tabCount = tabs;
        int start = 0;
        boolean obind = false;
        Constraint cn = this.constraints.isEmpty() ? null : this.constraints.get(0);
        if (cn instanceof BoundConstraint bc) {
            if (bc.getIsObjectBinding()) {
                start = 1;
                buf.append(bc.toFactBindingPPString());
                // since the first Constraint is a fact binding we
                // change the padding to 1 space
                obind = true;
            }
        }
        if (this.negated) {
            buf.append(padding(tabCount) + "(not" + Constants.LINEBREAK);
            tabCount++;
        }
        buf.append(padding(tabCount) + "(" + this.templateName + Constants.LINEBREAK);
        for (int idx = start; idx < this.constraints.size(); idx++) {
            Constraint cnstr = this.constraints.get(idx);
            if (!printed(cnstr)) {
                continue;
            }
            if (this.negated) {
                buf.append(padding(tabCount) + cnstr.toPPString());
            } else {
                // tabCount - 1 since constraint toPPString already pads
                buf.append(padding(tabCount - 1) + cnstr.toPPString());
            }
        }
        if (this.negated) {
            buf.append(padding(tabCount) + ")" + Constants.LINEBREAK);
        }
        if (obind && !this.negated) {
            buf.append(padding(tabCount + 1) + ")" + Constants.LINEBREAK);
        } else {
            buf.append(padding(tabCount) + ")" + Constants.LINEBREAK);
        }
        return buf.toString();
    }

    protected String padding(int count) {
        String pad = "";
        for (int idx = 0; idx < count; idx++) {
            pad += "  ";
        }
        return pad;
    }

    public ConditionCompiler getCompiler(RuleCompiler ruleCompiler) {
        return CompilerProvider.getInstance(ruleCompiler).objectConditionCompiler;
    }

    public ConditionCompiler getCompiler(QueryCompiler ruleCompiler) {
        return CompilerProvider.getInstance(ruleCompiler).objectConditionCompiler;
    }

    public ConditionCompiler getCompiler(GraphQueryCompiler ruleCompiler) {
        return CompilerProvider.getInstance(ruleCompiler).objectConditionCompiler;
    }

    public boolean isHasNotEqual() {
        return hasNotEqual;
    }

    public void setHasNotEqual(boolean hasNotEqual) {
        this.hasNotEqual = hasNotEqual;
    }

    public boolean isHasPredicateJoin() {
        return hasPredicateJoin;
    }

    public void setHasPredicateJoin(boolean hasPredicateJoin) {
        this.hasPredicateJoin = hasPredicateJoin;
    }
}
