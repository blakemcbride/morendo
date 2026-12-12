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

import org.morendo.rule.Rule;

import java.util.ArrayList;

/**
 * @author Peter Lin
 *     <p>Deffact is a concrete implementation of Fact interface. It is equivalent to deffact in
 *     CLIPS.
 */
public class Deffact implements Fact {

    /** */
    private static final long serialVersionUID = 1L;

    protected Template deftemplate = null;

    @SuppressWarnings("serial") // payload; serializable only if the value is
    protected Object objInstance;

    protected BaseSlot[] slots = null;

    protected BaseSlot[] boundSlots = null;

    /** the Fact id must be unique, since we use it for the indexes */
    protected long id;

    private long timeStamp = 0;

    protected boolean hasBinding = false;

    private transient EqualityIndex Eindex = null;

    /**
     * this is the default constructor
     *
     * @param instance
     * @param values
     */
    public Deffact(Template template, Object instance, BaseSlot[] values, long id) {
        this.deftemplate = template;
        this.objInstance = instance;
        this.slots = values;
        this.id = id;
        this.timeStamp = System.currentTimeMillis();
    }

    /**
     * @param util
     */
    public void compileBinding(Rule util) {
        ArrayList<BaseSlot> list = new ArrayList<>();
        for (int idx = 0; idx < this.slots.length; idx++) {
            if (this.slots[idx].value instanceof BoundParam) {
                this.hasBinding = true;
                list.add(this.slots[idx]);
                BoundParam bp = (BoundParam) this.slots[idx].value;
                Binding bd = util.getBinding(bp.getVariableName());
                if (bd != null) {
                    bp.rowId = bd.getLeftRow();
                    bp.column = bd.getLeftIndex();
                }
            } else if (this.slots[idx].value instanceof FunctionParam2 fp2) {
                // a nested call: its own bound parameters are resolved against the rule
                this.hasBinding = true;
                list.add(this.slots[idx]);
                fp2.configure(null, util);
            } else if (this.slots[idx] instanceof MultiSlot ms
                    && ms.getValue() instanceof Object[] values
                    && java.util.Arrays.stream(values)
                            .anyMatch(
                                    v -> v instanceof BoundParam || v instanceof FunctionParam2)) {
                // a multislot with variables or calls among its values: it was left out, so
                // with a bound single slot beside it, (items x ?k y) (n ?k), its variables
                // were never resolved and read nil
                this.hasBinding = true;
                list.add(this.slots[idx]);
                for (Object v : values) {
                    if (v instanceof FunctionParam2 fp2) {
                        fp2.configure(null, util);
                    }
                }
            }
        }
        if (list.size() > 0) {
            this.boundSlots = list.toArray(new Slot[list.size()]);
        }
    }

    /**
     * In some cases, a deffact may have bindings. This is a design choice. When rules are parsed
     * and compiled, actions that assert facts are converted to Deffact instances with BoundParam
     * for the slot value.
     *
     * @return
     */
    public boolean hasBinding() {
        return this.hasBinding;
    }

    public void resolveValues(Rete engine, Fact[] triggerFacts) {
        for (int idx = 0; idx < this.boundSlots.length; idx++) {
            if ((this.boundSlots[idx] instanceof MultiSlot)
                    && !(this.boundSlots[idx].value instanceof BoundParam)) {
                // for multislot we have to resolve each slot
                Object[] mvals = ((MultiSlot) this.boundSlots[idx]).getValue();
                for (int mdx = 0; mdx < mvals.length; mdx++) {
                    if (mvals[mdx] instanceof BoundParam) {
                        BoundParam bp = (BoundParam) mvals[mdx];
                        bp.setResolvedValue(
                                engine.getWorkingMemory().boundValue(bp.getVariableName()));
                    } else if (mvals[mdx] instanceof FunctionParam2 fp2) {
                        // a call among the values, (l ?k (+ ?k 1))
                        fp2.setEngine(engine);
                        fp2.setFacts(triggerFacts);
                    }
                }
            } else if (this.boundSlots[idx].value instanceof BoundParam) {
                BoundParam bp = (BoundParam) this.boundSlots[idx].value;
                // a slot variable reads the fact, unless (bind) gave it a new value
                if (bp.column > -1 && !engine.getWorkingMemory().isRebound(bp.getVariableName())) {
                    bp.setFact(triggerFacts);
                } else {
                    // the fact an earlier firing left would be read first
                    bp.fact = null;
                    bp.setResolvedValue(engine.getWorkingMemory().boundValue(bp.getVariableName()));
                }
            } else if (this.boundSlots[idx].value instanceof FunctionParam2 fp2) {
                fp2.setEngine(engine);
                fp2.setFacts(triggerFacts);
            }
        }
    }

    /** A multislot's values with each variable and call replaced by its value, lists spliced in. */
    static Object[] spliceValues(Rete engine, Object[] values) {
        java.util.List<Object> out = new java.util.ArrayList<>();
        for (Object v : values) {
            Object val = v;
            if (v instanceof BoundParam bp) {
                val = engine.getWorkingMemory().boundValue(bp.getVariableName());
            } else if (v instanceof FunctionParam2 fp2) {
                fp2.setEngine(engine);
                val = fp2.evaluate();
            }
            if (val instanceof Object[] list) {
                out.addAll(java.util.Arrays.asList(list));
            } else if (val instanceof java.util.Collection<?> c) {
                out.addAll(c);
            } else {
                out.add(val);
            }
        }
        return out.toArray();
    }

    /** The value a nested call produced, shaped for the slot it goes into. */
    static Object callValue(BaseSlot target, Object value) {
        if (target instanceof MultiSlot) {
            if (value instanceof Object[]) {
                return value;
            } else if (value instanceof java.util.Collection<?> c) {
                return c.toArray();
            } else if (value == null) {
                // a call that gave nothing: no field
                return new Object[0];
            }
            return new Object[] {value};
        }
        // a call that gave nothing (Java null) is nil: a null slot value threw in slotHash. The
        // slot's type is checked when the fact is asserted (Deftemplate.typedValue)
        return value == null ? Symbol.NIL : value;
    }

    /**
     * Method returns the value of the given slot at the id.
     *
     * @param id
     * @return
     */
    public Object getSlotValue(int id) {
        return this.slots[id].value;
    }

    /*
     * *
     * Method will iterate over the slots until finds the match.
     * If no match is found, it return -1.
     */
    public int getSlotId(String name) {
        int col = -1;
        for (int idx = 0; idx < slots.length; idx++) {
            if (slots[idx].getName().equals(name)) {
                col = idx;
                break;
            }
        }
        return col;
    }

    /**
     * If the fact is a shadow fact, it will return the object instance. If the fact is just a
     * deffact and isn't a shadow fact, it return null.
     *
     * @return
     */
    public Object getObjectInstance() {
        return this.objInstance;
    }

    /**
     * Method will return the fact in a string format.
     *
     * @return
     */
    public String toFactString() {
        StringBuilder buf = new StringBuilder();
        buf.append("f-" + id + " (" + this.deftemplate.getName());
        if (this.slots.length > 0) {
            buf.append(" ");
        }
        for (int idx = 0; idx < this.slots.length; idx++) {
            buf.append(slotText(this.slots[idx]));
        }
        buf.append(")");
        return buf.toString();
    }

    /**
     * The fact as save-facts writes it for load-facts to read back: as {@link #toPPString} prints
     * it, except that a time is written as a quoted ISO-8601 string (bare, it could not be read).
     */
    public String toSaveString() {
        StringBuilder buf = new StringBuilder("(" + this.deftemplate.getName());
        for (BaseSlot slot : this.slots) {
            String value = saveText(slot.value);
            buf.append(" (").append(slot.getName()).append(value.isEmpty() ? "" : " " + value);
            buf.append(")");
        }
        return buf.append(")").toString();
    }

    private static String saveText(Object value) {
        if (value instanceof java.time.Instant || value instanceof java.util.Date) {
            // getTime(), not toInstant(): java.sql.Date and java.sql.Time refuse the latter
            Object time =
                    value instanceof java.util.Date d
                            ? java.time.Instant.ofEpochMilli(d.getTime())
                            : value;
            return ConversionUtils.quote(time.toString());
        } else if (value instanceof Object[] list) {
            StringBuilder buf = new StringBuilder();
            for (Object element : list) {
                buf.append(buf.length() > 0 ? " " : "").append(saveText(element));
            }
            return buf.toString();
        }
        if (value instanceof Fact fact) {
            // a fact held in a slot is saved as its id, which the fact functions take; it was
            // written <Fact-2>, which load-facts cannot read
            return String.valueOf(fact.getFactId());
        }
        return ConversionUtils.formatSlot(value);
    }

    /** A slot as printed: (name value), and (name) for an empty multislot. */
    /** The fact as ppfact prints it: one slot to a line, as CLIPS does. */
    public String toPrettyString() {
        StringBuilder buf = new StringBuilder("(" + this.deftemplate.getName());
        for (BaseSlot slot : this.slots) {
            String value = ConversionUtils.formatSlot(slot.value);
            buf.append(Constants.LINEBREAK)
                    .append("   (")
                    .append(slot.getName())
                    .append(value.isEmpty() ? "" : " " + value)
                    .append(')');
        }
        return buf.append(')').toString();
    }

    private static String slotText(BaseSlot slot) {
        String value = ConversionUtils.formatSlot(slot.value);
        return "(" + slot.getName() + (value.isEmpty() ? "" : " " + value) + ") ";
    }

    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        buf.append("(" + this.deftemplate.getName());
        if (this.slots.length > 0) {
            buf.append(" ");
        }
        for (int idx = 0; idx < this.slots.length; idx++) {
            if (this.slots[idx].value instanceof BoundParam) {
                BoundParam bp = (BoundParam) this.slots[idx].value;
                buf.append("(" + this.slots[idx].getName() + " ?" + bp.getVariableName() + ") ");
            } else {
                buf.append(slotText(this.slots[idx]));
            }
        }
        buf.append(")");
        return buf.toString();
    }

    /**
     * Returns the string format for the fact without the fact-id. this is used to make sure that if
     * an user asserts an equivalent fact, we can easily check it.
     *
     * @return
     */
    /**
     * Checks the single-field values against the types their slots were declared with, as {@link
     * Deftemplate#typedValue} does, before the fact is asserted. A fact of a Java object has the
     * types of its properties and is not checked.
     */
    public void checkSlotTypes() {
        if (this.objInstance != null || this.slots == null) {
            return;
        }
        for (BaseSlot slot : this.slots) {
            if (!(slot instanceof MultiSlot)) {
                if (slot.value instanceof Object[]) {
                    throw Deftemplate.severalValues(this.deftemplate.getName(), slot.getName());
                }
                slot.value = Deftemplate.typedValue(this.deftemplate.getName(), slot, slot.value);
            } else if (slot instanceof MultiSlot ms
                    && ms.getFieldType() != ValueType.OBJECT
                    && slot.value instanceof Object[] fields) {
                // a multislot's type applies to each of its fields
                Slot field = new Slot(slot.getName());
                field.setValueType(ms.getFieldType());
                Object[] typed = new Object[fields.length];
                for (int i = 0; i < fields.length; i++) {
                    typed[i] = Deftemplate.typedValue(this.deftemplate.getName(), field, fields[i]);
                }
                slot.value = typed;
            }
        }
    }

    public EqualityIndex equalityIndex() {
        if (this.Eindex == null) {
            this.Eindex = new EqualityIndex(this);
        }
        return this.Eindex;
    }

    /**
     * this is used by the EqualityIndex class
     *
     * @return
     */
    public int slotHash() {
        int hash = 0;
        for (int idx = 0; idx < this.slots.length; idx++) {
            // by value as slotEquals compares, not by Java type and decimal scale
            hash +=
                    this.slots[idx].getName().hashCode()
                            + Evaluate.factKey(this.slots[idx].value).hashCode();
        }
        if (this.objInstance != null) {
            // the object itself, as slotEquals compares it
            hash += System.identityHashCode(this.objInstance);
        }
        return hash;
    }

    /** Return the long factId */
    public long getFactId() {
        return this.id;
    }

    /**
     * if the factId is -1, the fact will get will the next fact id from Rete and set it. Otherwise,
     * the fact will use the same one.
     *
     * @param engine
     */
    public void setFactId(Rete engine) {
        if (this.id == -1) {
            this.id = engine.nextFactId();
        }
    }

    /**
     * this is used to reset the id, in the event an user tries to assert the same fact again, we
     * reset the id to the existing one.
     *
     * @param fact
     */
    public void resetID(Fact fact) {
        this.id = fact.getFactId();
    }

    /** update the slots */
    public void updateSlots(Rete engine, BaseSlot[] updates) {
        java.util.Set<Integer> given = new java.util.HashSet<>();
        for (int idx = 0; idx < updates.length; idx++) {
            BaseSlot uslot = updates[idx];
            if (!given.add(uslot.getId())) {
                throw new IllegalArgumentException(
                        "slot "
                                + uslot.getName()
                                + " of "
                                + this.deftemplate.getName()
                                + " is given twice");
            }
            BaseSlot target = this.slots[uslot.getId()];
            if (!(target instanceof MultiSlot)
                    && uslot.value instanceof Object[] none
                    && none.length == 0) {
                throw new IllegalArgumentException(
                        "slot "
                                + target.getName()
                                + " of template "
                                + this.deftemplate.getName()
                                + " takes one value");
            }
            if (uslot.value instanceof BoundParam bp) {
                Object val = engine.getBinding(bp.getVariableName());
                target.value = target instanceof MultiSlot ? callValue(target, val) : val;
            } else if (uslot.value instanceof Object[] values && target instanceof MultiSlot) {
                // (modify ?f (items ?x $?rest)): the variables' values, lists spliced in (the
                // variables used to be stored as they were)
                target.value = spliceValues(engine, values);
            } else if (uslot.value instanceof FunctionParam2 fp2) {
                fp2.setEngine(engine);
                this.slots[uslot.getId()].value =
                        callValue(this.slots[uslot.getId()], fp2.evaluate());
            } else {
                // one value in a multislot is a list of one ((items a) was stored as a, so a
                // modify to the same value was taken for a change)
                target.value =
                        target instanceof MultiSlot ? callValue(target, uslot.value) : uslot.value;
            }
        }
        this.timeStamp = System.currentTimeMillis();
        this.Eindex = null;
    }

    /** Return the deftemplate for the fact */
    public Template getDeftemplate() {
        return this.deftemplate;
    }

    /** the implementation returns nano time */
    /** The change that last asserted the fact; not serialized state worth keeping. */
    private transient long recency = 0;

    public long getRecency() {
        return this.recency;
    }

    public void setRecency(long recency) {
        this.recency = recency;
    }

    public long timeStamp() {
        return this.timeStamp;
    }

    /** The fact is asserted again: a temporal window counts from now. */
    public void renewTimeStamp() {
        this.timeStamp = System.currentTimeMillis();
    }

    /**
     * the current implementation only compares the values, since the slot names are equal. It would
     * be a waste of time to compare the slot names. The exception to the case is when a deftemplate
     * is changed. Since that feature isn't supported yet, it's currently not an issue. Even if
     * updating deftemplates is added in the future, the deffacts need to be updated. If the
     * deffacts weren't updated, it could lead to NullPointerExceptions.
     *
     * @param fact
     * @return
     */
    public boolean slotEquals(Fact fact) {
        // the facts of two Java objects are two facts, however equal the objects and their
        // properties (two beans with a value-based equals were taken for a duplicate, and the
        // second never matched)
        if (this.objInstance != ((Deffact) fact).objInstance) {
            return false;
        }
        boolean eq = true;
        BaseSlot[] cslots = ((Deffact) fact).slots;
        for (int idx = 0; idx < this.slots.length; idx++) {
            // lists compare by their elements (arrays used to compare by identity, so two
            // facts with equal multislots were never duplicates)
            // and numbers by value (2.5 and 2.50, 3 and the Integer 3 are one value)
            if (!Evaluate.factKey(this.slots[idx].value)
                    .equals(Evaluate.factKey(cslots[idx].value))) {
                eq = false;
                break;
            }
        }
        return eq;
    }

    /**
     * Convenience method for cloning a fact. If a slot's value is a BoundParam, the cloned fact
     * uses the value of the BoundParam.
     *
     * @return
     */
    /**
     * A copy of this fact with the same id and the same slot values (a list value is copied), for
     * modify: the copy takes the new values and replaces this fact in working memory, so this fact
     * keeps the values a firing rule matched.
     */
    public Deffact copyForModify() {
        Deffact copy = new Deffact(deftemplate, this.objInstance, copySlots(), this.id);
        return copy;
    }

    /** The slots of this fact, copied with their current values. */
    protected BaseSlot[] copySlots() {
        BaseSlot[] copy = deftemplate.cloneAllSlots();
        for (int idx = 0; idx < copy.length; idx++) {
            Object val = this.slots[idx].value;
            copy[idx].value = val instanceof Object[] list ? list.clone() : val;
        }
        return copy;
    }

    public Deffact cloneFact() {
        Deffact newfact =
                new Deffact(deftemplate, this.objInstance, deftemplate.cloneAllSlots(), -1);
        BaseSlot[] slts = newfact.slots;
        for (int idx = 0; idx < slts.length; idx++) {
            // probably need to revisit this and make sure
            if (this.slots[idx].value instanceof FunctionParam2 fp2) {
                slts[idx].value = callValue(slts[idx], fp2.evaluate());
            } else if (this.slots[idx].value instanceof BoundParam bp) {
                // the variable's value; nil for none (a STRING slot's toString threw on null,
                // and the type is checked when the fact is asserted)
                Object val = bp.getValue();
                slts[idx].value =
                        slts[idx] instanceof MultiSlot
                                ? callValue(slts[idx], val)
                                : (val == null ? Symbol.NIL : val);
            } else if (this.slots[idx] instanceof MultiSlot) {
                // it's multislot so we have to replace the bound values
                // correctly
                // the value of a variable that holds a list takes its fields' places, (items x
                // $?rest) (it used to be stored as one field holding the list)
                java.util.List<Object> mval = new java.util.ArrayList<>();
                for (Object v : ((MultiSlot) this.slots[idx]).getValue()) {
                    Object val = v;
                    if (v instanceof BoundParam boundParam) {
                        val = boundParam.getValue();
                    } else if (v instanceof FunctionParam2 fp2) {
                        // a call among the values; a list it returns is spliced in, as in CLIPS
                        val = callValue(this.slots[idx], fp2.evaluate());
                    }
                    if ((v instanceof BoundParam || v instanceof FunctionParam2)
                            && val instanceof Object[] list) {
                        mval.addAll(java.util.Arrays.asList(list));
                    } else {
                        mval.add(val);
                    }
                }
                slts[idx].value = mval.toArray();
            } else {
                slts[idx].value = this.slots[idx].value;
            }
        }
        return newfact;
    }

    /**
     * this will make sure the fact is GC immediately. Note for shadown facts of objects, retract
     * method does not automatically clear the references. this is so that functions can still use
     * the shadow in the action of the rule after it is retracted from the working memory. Clear
     * will set the id, slots, template, and object instance to null. Once clear is called, the
     * deffact is cleared of all data.
     */
    public void clear() {
        this.deftemplate = null;
        this.objInstance = null;
        this.slots = null;
        this.id = 0;
        this.timeStamp = 0;
    }
}
