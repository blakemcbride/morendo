/*
 * Copyright 2002-2008 Peter Lin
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
 *     <p>BoundParam is a parameter that is a binding. The test node will need to call
 *     setFact(Fact[] facts) so the parameter can access the value.
 */
public final class BoundParam extends AbstractParam {

    /** */

    /** The fact */
    protected Fact fact = null;

    protected Object resolvedVal = null;

    /**
     * Column refers to the column of the fact. the value of the column should be a non-negative
     * integer.
     */
    protected int column = -1;

    /** the int value defining the valueType */
    protected ValueType valueType = null;

    /** the row id of the fact as defined by the rule */
    protected int rowId = -1;

    /** By default the action is assert */
    protected int actionType = Constants.ACTION_ASSERT;

    /** the name of the variable */
    protected String variableName = null;

    /** if the binding is for a multislot, it should be set to true. by default, it is false. */
    protected boolean isMultislot = false;

    /** True for a variable of a rule's actions, which (bind) may give a new value. */
    protected boolean action = false;

    /** Whether the actions bound the variable anew; set by resolveBinding. */
    private boolean rebound = false;

    public BoundParam() {
        super();
    }

    /** */
    public BoundParam(int col, ValueType vType) {
        super();
        this.column = col;
        this.valueType = vType;
        this.objBinding = true;
    }

    public BoundParam(int col, ValueType vType, boolean objBinding) {
        super();
        this.column = col;
        this.valueType = vType;
        this.objBinding = objBinding;
    }

    public BoundParam(int row, int col, ValueType vType, boolean obj) {
        super();
        this.rowId = row;
        this.column = col;
        this.valueType = vType;
        this.objBinding = obj;
    }

    public BoundParam(Fact fact) {
        this.fact = fact;
        this.objBinding = true;
        this.valueType = ValueType.FACT;
    }

    public String getVariableName() {
        return this.variableName;
    }

    public void setVariableName(String value) {
        if (value.substring(0, 1).equals("?")) {
            this.variableName = value.substring(1);
        } else {
            this.variableName = value;
        }
    }

    /** get the value type */
    public ValueType getValueType() {
        return this.valueType;
    }

    /** Gives the variable the value that {@link #getValue()}, which has no engine, answers. */
    public void resolveBinding(Rete engine) {
        // a variable of a pattern reads its fact, unless the actions bound it anew
        this.rebound =
                this.fact != null
                        && this.action
                        && this.column >= 0
                        && engine.getWorkingMemory().isRebound(this.variableName);
        if ((this.fact == null || this.rebound) && this.variableName != null) {
            this.resolvedVal = engine.getBinding(this.variableName);
            this.unbound =
                    this.resolvedVal == null
                            && !engine.getWorkingMemory().isBound(this.variableName);
        }
    }

    /** Whether resolveBinding found no value; reading the parameter is an error then. */
    private boolean unbound = false;

    /**
     * The value of the slot, or the one resolveBinding found. An unbound variable is an error, as
     * in CLIPS (it was read as nothing); only {@code foreach} and {@code defglobal}, which take the
     * variable itself, leave it unread.
     */
    public Object getValue() {
        if (fact != null && !this.rebound) {
            return this.fact.getSlotValue(this.column);
        } else if (this.unbound) {
            throw new IllegalArgumentException("variable ?" + this.variableName + " is unbound");
        } else {
            return this.resolvedVal;
        }
    }

    /** method will try to resolve the variable and return the value. */
    public Object getValue(Rete engine, ValueType valueType) {
        if (this.fact != null) {
            if (this.action && engine.getWorkingMemory().isRebound(this.variableName)) {
                // (bind ?x ...) in the actions: every later read sees the new value (nested
                // calls and loop conditions read the fact's slot and saw the old one). The same
                // for a fact variable (?f <- ...) a fact-set query or a loop uses as its own
                return text(engine.getBinding(this.variableName), valueType);
            }
            if (this.column < 0) {
                // a fact binding (?f <- ...): the Java object behind a shadow fact, else the fact
                Object instance = this.fact.getObjectInstance();
                return instance != null ? instance : this.fact.base();
            }
            return text(this.fact.getSlotValue(this.column), valueType);
        }
        return text(engine.getWorkingMemory().boundValue(this.variableName), valueType);
    }

    /** A function asking for text takes a symbol's name. */
    private static Object text(Object value, ValueType valueType) {
        return valueType == ValueType.STRING && value instanceof Symbol symbol
                ? symbol.name()
                : value;
    }

    /** Marks the variable as one of a rule's actions. */
    public void setAction(boolean action) {
        this.action = action;
    }

    public void setResolvedValue(Object val) {
        this.resolvedVal = val;
        this.unbound = false;
    }

    /**
     * Return the fact
     *
     * @return
     */
    /**
     * The fact the variable reads: the fact itself, not a multislot pattern's segmentation of it.
     */
    public Fact getFact() {
        return this.fact == null ? null : this.fact.base();
    }

    /**
     * The fact a fact-address variable (?f &lt;- pattern) is bound to; null for every other
     * variable, a slot variable included, whose value is the slot's.
     */
    public Fact getFactAddress() {
        return this.column < 0 ? getFact() : null;
    }

    /**
     * The same, unless the rule's actions gave the variable another value: a (bind), a loop or a
     * fact-set query using the name for its own variable. Null then, and the value is the engine's.
     */
    public Fact getFactAddress(Rete engine) {
        if (this.action && engine.getWorkingMemory().isRebound(this.variableName)) {
            return null;
        }
        return getFactAddress();
    }

    /**
     * The TestNode should call this method to set the fact. The fact should never be null, since it
     * has to have matched preceding patterns. We may be able to remove the check for null. If the
     * row id is less than zero, it means the binding is an object binding.
     *
     * @param facts
     */
    public void setFact(Fact[] facts) {
        if (facts != null && rowId > -1 && rowId < facts.length && facts[rowId] != null) {
            this.fact = facts[rowId];
        }
    }

    /**
     * The method will return the Object instance for the given shadow fact
     *
     * @return
     */
    public Object getObjectRef() {
        return this.fact.getObjectInstance();
    }

    /**
     * if the binding is bound to an object, the method will return true. By default, the method
     * will return false.
     *
     * @return
     */
    public boolean isObjectBinding() {
        return this.objBinding;
    }

    /**
     * If the binding is bound to an object, call the method with true.
     *
     * @param obj
     */
    public void setObjectBinding(boolean obj) {
        this.objBinding = obj;
    }

    /**
     * if the binding is for a multislot, it will return true. by default is is false.
     *
     * @return
     */
    public boolean isMultislot() {
        return this.isMultislot;
    }

    /**
     * only set the multislot to true if the slot is defined as a multislot
     *
     * @param multi
     */
    public void setIsMultislot(boolean multi) {
        this.isMultislot = multi;
    }

    /**
     * In some cases, we need to know what the action for the parameter.
     *
     * @return
     */
    public int getActionType() {
        return this.actionType;
    }

    /**
     * Set the action for this bound parameter
     *
     * @param action
     */
    public void setActionType(int action) {
        this.actionType = action;
    }

    public void setRow(int row) {
        this.rowId = row;
    }

    /** The column of the fact the variable reads, -1 for a fact address or none. */
    public int getColumn() {
        return this.column;
    }

    public void setColumn(int col) {
        this.column = col;
        if (this.column == -1) {
            this.objBinding = true;
        }
    }

    /** reset sets the Fact handle to null */
    public void reset() {
        this.fact = null;
    }

    public String toPPString() {
        if (this.isMultislot) {
            return "$?" + this.variableName;
        } else {
            return "?" + this.variableName;
        }
    }

    public BoundParam clone() {
        BoundParam clone = new BoundParam(this.rowId, this.column, this.valueType, this.objBinding);
        clone.actionType = this.actionType;
        clone.fact = this.fact;
        clone.isMultislot = this.isMultislot;
        clone.action = this.action;
        clone.resolvedVal = this.resolvedVal;
        clone.variableName = this.variableName;
        return clone;
    }
}
