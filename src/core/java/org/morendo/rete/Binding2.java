/*
 * Copyright 2002-2009 Jamocha
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://jamocha.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.rete;

/**
 * @author Peter Lin
 *     <p>Binding2 is used for bindings that are are numeric comparison like >, <, >=, <=.
 */
public class Binding2 extends Binding {

    /** */
    protected Operator operator = Operator.EQUAL;

    protected Function function = null;
    protected Parameter[] params = null;
    protected String rightVariable = null;
    protected Object queryValue = null;

    /** */
    public Binding2(Operator operator) {
        super();
        this.operator = operator;
    }

    public Operator getOperator() {
        return this.operator;
    }

    public Function getFunction() {
        return function;
    }

    public void setFunction(Function function) {
        this.function = function;
    }

    public boolean isPredicate() {
        return isPredJoin;
    }

    public void setPredicate(boolean isPredicate) {
        this.isPredJoin = isPredicate;
    }

    public Parameter[] getParams() {
        return params;
    }

    public void setParams(Parameter[] params) {
        this.params = params;
    }

    public String getRightVariable() {
        return rightVariable;
    }

    public void setRightVariable(String rightVariable) {
        this.rightVariable = rightVariable;
    }

    public Object getQueryValue() {
        return this.queryValue;
    }

    public void setQueryValue(Object value) {
        this.queryValue = value;
    }

    /**
     * As {@link #evaluate(Fact[], Fact, Rete)} in a rule's network, where an error is kept for the
     * end of the change and answers {@code onError}.
     */
    boolean matches(Fact[] left, Fact right, Rete engine, boolean onError) {
        return engine.matches(() -> evaluate(left, right, engine), onError);
    }

    public boolean evaluate(Fact[] left, Fact right, Rete engine) {
        if (this.function != null) {
            Fact[] facts = new Fact[left.length + 1];
            System.arraycopy(left, 0, facts, 0, left.length);
            facts[left.length] = right;
            Parameter[] funcParams = this.getParameters(facts, engine);
            ReturnVector rv = this.function.executeFunction(engine, funcParams);
            return org.morendo.rete.functions.Truth.isTrue(rv);
        } else if (left.length > leftrow) {
            return Evaluate.evaluate(operator, leftValue(left), right.getSlotValue(rightIndex));
        } else {
            return false;
        }
    }

    protected Parameter[] getParameters(Fact[] facts, Rete engine) {
        if (params != null) {
            Parameter[] newparams = new Parameter[this.params.length];
            for (int i = 0; i < this.params.length; i++) {
                if (params[i] instanceof BoundParam) {
                    ValueParam vp = new ValueParam();
                    BoundParam bp = (BoundParam) params[i];
                    newparams[i] = vp;
                    vp.objBinding = bp.objBinding;
                    vp.valueType = bp.valueType;
                    if (bp.rowId < 0 || bp.rowId >= facts.length) {
                        // a global or a query parameter: its current value
                        vp.value = engine.getBinding(bp.getVariableName());
                    } else if (bp.column < 0) {
                        // a fact binding, ?f: the fact, not the wrapper a multifield pattern
                        // passes ((eq ?r ?f) was false for the same fact)
                        Fact f = facts[bp.rowId].base();
                        vp.value = f.getObjectInstance() != null ? f.getObjectInstance() : f;
                    } else {
                        vp.value = facts[bp.rowId].getSlotValue(bp.column);
                    }
                } else if (params[i] instanceof FunctionParam2) {
                    FunctionParam2 fp = new FunctionParam2();
                    newparams[i] = fp;
                    fp.setEngine(engine);
                    fp.func = ((FunctionParam2) params[i]).func;
                    fp.funcName = ((FunctionParam2) params[i]).funcName;
                    fp.objBinding = ((FunctionParam2) params[i]).objBinding;
                    fp.setParameters(((FunctionParam2) params[i]).getParameters());
                    // after the parameters, so that calls nested deeper get the facts too
                    fp.setFacts(facts);
                } else if (params[i] instanceof ValueParam) {
                    ValueParam vp = (ValueParam) params[i];
                    newparams[i] = vp.cloneParameter();
                }
            }
            return newparams;
        }
        return this.params;
    }

    public String toBindString() {
        StringBuilder buf = new StringBuilder();
        buf.append("(" + this.leftrow + ")(");
        buf.append(this.leftIndex);
        if (function != null) {
            buf.append(") " + function.getName() + " (0)(");
        } else {
            buf.append(") " + ConversionUtils.getPPOperator(operator) + " (0)(");
        }
        buf.append(this.rightIndex);
        buf.append(") ?" + this.rightVariable);
        return buf.toString();
    }

    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        if (!isPredJoin) {
            buf.append("?" + varName + " (" + this.leftrow + ")(");
            buf.append(this.leftIndex);
            if (function != null) {
                buf.append(") " + CallText.of(function.getName(), params) + " ");
            } else {
                buf.append(") " + ConversionUtils.getPPOperator(operator) + " (0)(");
            }
            buf.append(this.rightIndex);
            if (this.rightVariable != null) {
                buf.append(") ?" + this.rightVariable);
            } else {
                buf.append(")");
            }
        } else if (function != null) {
            buf.append(CallText.of(function.getName(), params));
        } else {
            buf.append(ConversionUtils.getPPOperator(operator));
        }
        return buf.toString();
    }
}
