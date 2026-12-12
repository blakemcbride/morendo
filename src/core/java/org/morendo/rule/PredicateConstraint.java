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

import org.morendo.rete.BoundParam;
import org.morendo.rete.CallText;
import org.morendo.rete.Constants;
import org.morendo.rete.FunctionParam2;
import org.morendo.rete.Parameter;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rete.functions.FactSetTemplate;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * @author Peter Lin
 *     <p>Predicate constraint binds the slot and then performs some function on it. For example
 *     (myslot ?s&:(> ?s 100) )
 */
public final class PredicateConstraint implements Constraint {

    /**
     * The column the constraint tests: -1 for its slot, else a field of a multislot pattern, which
     * {@link MultifieldConstraint} places after the template's slots.
     */
    private int column = -1;

    public int getColumn() {
        return this.column;
    }

    public void setColumn(int column) {
        this.column = column;
    }

    /** */

    /** the name of the slot */
    protected String name = null;

    /** the name of the variable */
    protected String varName = null;

    /** the name of the function */
    protected String functionName = null;

    protected Object value = null;

    protected ArrayList<Object> parameters =
            new ArrayList<>(); // Should be Parameter, but needs re-factor parser

    protected boolean isPredicateJoin = false;

    /** The variables this constraint's pattern declares, with their columns. */
    private java.util.Map<String, Integer> localColumns = java.util.Map.of();

    protected boolean reverseOperator = false;

    /** */
    public PredicateConstraint() {
        super();
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rule.Constraint#getName()
     */
    public String getName() {
        return this.name;
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rule.Constraint#setName(java.lang.String)
     */
    public void setName(String name) {
        this.name = name;
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rule.Constraint#getValue()
     */
    public Object getValue() {
        return this.value;
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rule.Constraint#setValue(java.lang.Object)
     */
    public void setValue(Object val) {
        this.value = val;
    }

    public String getVariableName() {
        return this.varName;
    }

    public void setVariableName(String name) {
        this.varName = name;
    }

    public String getFunctionName() {
        return this.functionName;
    }

    public void setFunctionName(String func) {
        this.functionName = func;
    }

    public boolean isPredicateJoin() {
        return this.isPredicateJoin;
    }

    public void addParameters(List<Object> params) {
        this.parameters.addAll(params);
        // we try to set the value
        for (int idx = 0; idx < parameters.size(); idx++) {
            Object p = parameters.get(idx);
            // for now, a simple implementation
            if (p instanceof ValueParam valueParam) {
                this.setValue((valueParam).getValue());
                if (idx == 0) {
                    this.reverseOperator = true;
                }
            } else if (p instanceof BoundParam bp) {
                if (!bp.getVariableName().equals(this.varName) && !isGlobal(bp)) {
                    this.setValue(p);
                }
            }
        }
        // the predicate joins two patterns when it uses a variable other than the slot's own;
        // globals are read from the engine and nested calls are searched as well
        Set<String> others = new LinkedHashSet<>();
        collectVariables(this.parameters, others);
        this.isPredicateJoin = !others.isEmpty();
    }

    /**
     * Tells the predicate which variables its own pattern declares. One that uses no other variable
     * tests the fact alone: {@code (range (lo ?lo) (hi ?hi&:(< ?hi ?lo)))} is an alpha test, not a
     * join.
     */
    public void setLocalVariables(java.util.Map<String, Integer> local) {
        setLocalVariables(local, name -> false);
    }

    /**
     * The same, where some variables are read from elsewhere (a query's parameters) and are neither
     * local nor joins.
     */
    public void setLocalVariables(
            java.util.Map<String, Integer> local, java.util.function.Predicate<String> external) {
        this.localColumns = local;
        Set<String> others = new LinkedHashSet<>();
        collectVariables(this.parameters, others);
        others.removeAll(local.keySet());
        others.removeIf(external);
        this.isPredicateJoin = !others.isEmpty();
    }

    /** Points the pattern's other variables at their slots of the fact being tested (row 0). */
    public void bindLocalVariables(Parameter[] params) {
        bindLocalVariables(params, 0);
    }

    /**
     * The same for a join, where the fact being tested sits at the given row: a variable of a
     * negated pattern is bound by no rule binding, so only this reaches it.
     */
    public void bindLocalVariables(Parameter[] params, int row) {
        if (this.localColumns == null) {
            return;
        }
        for (Parameter p : params) {
            if (p instanceof BoundParam bp) {
                Integer column = this.localColumns.get(bp.getVariableName());
                if (column != null && !bp.getVariableName().equals(this.varName)) {
                    bp.setColumn(column);
                    bp.setRow(row);
                }
            } else if (p instanceof FunctionParam2 fp && fp.getParameters() != null) {
                bindLocalVariables(fp.getParameters(), row);
            }
        }
    }

    /** The variables the predicate reads besides its own and the globals, nested calls included. */
    public Set<String> otherVariables() {
        Set<String> names = new LinkedHashSet<>();
        collectVariables(this.parameters, names);
        return names;
    }

    private static boolean isGlobal(BoundParam bp) {
        return bp.getVariableName().startsWith("*");
    }

    private void collectVariables(List<?> params, Set<String> names) {
        if (!params.isEmpty()
                && params.get(0) instanceof ValueParam vp
                && vp.getValue() instanceof List<?> sets
                && !sets.isEmpty()
                && sets.get(0) instanceof FactSetTemplate) {
            // the arguments of a fact-set query: its own variables are bound by the query, not
            // the rule (the predicate was refused: "?q is used before it is bound")
            Set<String> inner = new LinkedHashSet<>();
            collectPlain(params, inner);
            for (Object set : sets) {
                inner.remove(((FactSetTemplate) set).variable());
            }
            names.addAll(inner);
        } else {
            collectPlain(params, names);
        }
    }

    private void collectPlain(List<?> params, Set<String> names) {
        for (Object p : params) {
            if (p instanceof BoundParam bp) {
                if (!bp.getVariableName().equals(this.varName) && !isGlobal(bp)) {
                    names.add(bp.getVariableName());
                }
            } else if (p instanceof FunctionParam2 fp && fp.getParameters() != null) {
                collectVariables(List.of(fp.getParameters()), names);
            }
        }
    }

    /**
     * True for the form the operator alpha nodes evaluate directly: the slot's variable compared
     * with one literal, {@code (> ?x 5)} or {@code (> 5 ?x)}.
     */
    public boolean isSimpleOperator() {
        if (this.parameters.size() != 2) {
            return false;
        }
        Object a = this.parameters.get(0);
        Object b = this.parameters.get(1);
        return (isOwn(a) && b instanceof ValueParam) || (isOwn(b) && a instanceof ValueParam);
    }

    private boolean isOwn(Object p) {
        return p instanceof BoundParam bp && bp.getVariableName().equals(this.varName);
    }

    /**
     * Points every occurrence of the slot's own variable, nested calls included, at the fact being
     * tested: row 0 of the fact array and the slot's column. Globals are left to be read from the
     * engine.
     */
    public void bindOwnVariable(Parameter[] params, int column) {
        bindOwnVariable(params, 0, column);
    }

    /** The same for a join, where the fact being tested sits at the given row. */
    public void bindOwnVariable(Parameter[] params, int row, int column) {
        for (Parameter p : params) {
            if (p instanceof BoundParam bp) {
                if (bp.getVariableName().equals(this.varName)) {
                    bp.setColumn(column);
                    bp.setRow(row);
                }
            } else if (p instanceof FunctionParam2 fp && fp.getParameters() != null) {
                bindOwnVariable(fp.getParameters(), row, column);
            }
        }
    }

    public void addParameter(Parameter param) {
        this.parameters.add(param);
        if (param instanceof ValueParam valueParamValue) {
            this.setValue((valueParamValue).getValue());
        } else if (param instanceof BoundParam boundParam && this.varName == null) {
            this.varName = (boundParam).getVariableName();
        }
    }

    public List<?> getParameters() {
        return this.parameters;
    }

    public int parameterCount() {
        return this.parameters.size();
    }

    public boolean reverseOperator() {
        return this.reverseOperator;
    }

    /**
     * the purpose of normalize is to look at the order of the parameters and flip the operator if
     * necessary
     */
    public void normalize() {}

    public String toPPString() {
        Parameter[] written = this.parameters.toArray(new Parameter[0]);
        if (written.length == 0) {
            // made in Java: the variable against a value
            BoundParam variable = new BoundParam();
            variable.setVariableName(this.varName);
            written =
                    new Parameter[] {
                        variable,
                        this.value instanceof Parameter p
                                ? p
                                : new ValueParam(ValueType.OBJECT, this.value)
                    };
        }
        return "    ("
                + this.name
                + " ?"
                + this.varName
                + "&:"
                + CallText.of(this.functionName, written)
                + " )"
                + Constants.LINEBREAK;
    }

    //	public void addParameters(List<Object> params) {
    // TODO Auto-generated method stub

    //	}
}
