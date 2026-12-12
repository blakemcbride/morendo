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

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * @author Peter Lin Deftemplate is equivalent to CLIPS deftemplate<br>
 *     Deftemplate contains an array of slots that represent un-ordered facts. Currently,
 *     deftemplate does not have a reference to the corresponding Defclass, since many objects in
 *     java.beans and java.lang.reflect are not serializable. This means when ever we need to lookup
 *     the defclass from the deftemplate, we have to use the String form and do the lookup.
 *     <p>Some general design notes about the current implementation. In the case where a class is
 *     declared to create the deftemplate, the order of the slots are based on java Introspection.
 *     In the case where an user declares the deftemplate from console or directly, the order is the
 *     same as the string equivalent. The current implementation does not address redeclaring a
 *     deftemplate for a couple of reasons. The primary one is how does it affect the existing RETE
 *     nodes. One possible approach is to always add new slots to the end of the deftemplate and
 *     ignore the explicit order. Another is to recompute the deftemplate, binds and all nodes. The
 *     second approach is very costly and would make redeclaring a deftemplate undesirable.
 */
public class Deftemplate implements Template, Serializable {

    /** */
    private static final long serialVersionUID = 1L;

    protected Slot[] slots;

    private boolean watch = false;

    private String templateName = null;

    /** The text written after the name, or null. */
    private String comment = null;

    private Template parent = null;

    /**
     * Defclass and Deftemplate are decoupled, so it uses a string to look up the Defclass rather
     * than have a link to it. This is because the reflection classes are not serializable.
     */
    private String defclass = null;

    /** the temporal distance is in milliseconds */
    private long temporalDistance = 0;

    private boolean nonTemporalRule = false;

    public Deftemplate(String name, String defclass, Slot[] slots) {
        this.templateName = name;
        this.defclass = defclass;
        this.slots = slots;
    }

    public Deftemplate(String name, String defclass, Slot[] slots, Template parent) {
        this(name, defclass, slots);
        this.parent = parent;
    }

    public Deftemplate(String name) {
        this.templateName = name;
    }

    public Deftemplate(String name, Template parent) {
        this.templateName = name;
        this.parent = parent;
    }

    public Deftemplate() {}

    /**
     * checkName will see if the user defined the module to declare the template. if it is, it will
     * create the module and return it.
     *
     * @param engine
     * @return
     */
    public Module checkName(Rete engine) {
        if (this.templateName.indexOf("::") > 0) {
            String[] sp = this.templateName.split("::");
            this.templateName = sp[1];
            return engine.addModule(sp[0], false);
        } else {
            return null;
        }
    }

    public Template getParent() {
        return this.parent;
    }

    public String getComment() {
        return this.comment;
    }

    public void setComment(String text) {
        this.comment = text;
    }

    public void setParent(Template parent) {
        this.parent = parent;
    }

    /**
     * return whether the deftemplate should be watched
     *
     * @return
     */
    public boolean getWatch() {
        return this.watch;
    }

    /**
     * set whether the deftemplate should be watched
     *
     * @param watch
     */
    public void setWatch(boolean watch) {
        this.watch = watch;
    }

    /**
     * the template name is an alias for an object
     *
     * @param name
     */
    public String getName() {
        return this.templateName;
    }

    /**
     * Get the class the deftemplate represents
     *
     * @return
     */
    public String getClassName() {
        return this.defclass;
    }

    /**
     * Return the number of slots in the deftemplate
     *
     * @return
     */
    public int getNumberOfSlots() {
        return this.slots.length;
    }

    /**
     * Return all the slots
     *
     * @return
     */
    public Slot[] getAllSlots() {
        return this.slots;
    }

    public int getSlotsUsed() {
        int used = 0;
        for (int idx = 0; idx < slots.length; idx++) {
            if (slots[idx].getNodeCount() > 0) {
                used++;
            }
        }
        return used;
    }

    /**
     * A convienance method for finding the slot matching the String name.
     *
     * @param name
     * @return
     */
    public Slot getSlot(String name) {
        for (int idx = 0; idx < this.slots.length; idx++) {
            if (this.slots[idx].getName().equals(name)) {
                return this.slots[idx];
            }
        }
        return null;
    }

    /**
     * get the Slot at the given column id
     *
     * @param id
     * @return
     */
    public Slot getSlot(int id) {
        return this.slots[id];
    }

    /**
     * Look up the column index of the slot
     *
     * @param name
     * @return
     */
    public int getColumnIndex(String name) {
        for (int idx = 0; idx < this.slots.length; idx++) {
            if (this.slots[idx].getName().equals(name)) {
                return idx;
            }
        }
        return -1;
    }

    /**
     * convienance method for incrementing the column's use count.
     *
     * @param name
     */
    public void incrementColumnUseCount(String name) {
        for (int idx = 0; idx < this.slots.length; idx++) {
            if (this.slots[idx].getName().equals(name)) {
                this.slots[idx].incrementNodeCount();
            }
        }
    }

    public long getTemporalDistance() {
        return temporalDistance;
    }

    public void setTemporalDistance(long temporalDistance) {
        this.temporalDistance = temporalDistance;
    }

    public boolean getNonTemporalRules() {
        return this.nonTemporalRule;
    }

    public void setNonTemporalRules(boolean value) {
        this.nonTemporalRule = value;
    }

    /**
     * Method will create a Fact from the given object instance
     *
     * @param data
     * @return
     */
    public Fact createFact(Object data, Defclass clazz, long id) {
        // first we clone the slots
        BaseSlot[] values = cloneAllSlots();
        // now we set the values
        for (int idx = 0; idx < values.length; idx++) {
            Object val = clazz.copySlotValue(idx, data);
            if (val == null) {
                values[idx].value = Symbol.NIL;
            } else {
                values[idx].value = val;
            }
        }
        Deffact newfact = new Deffact(this, data, values, id);
        return newfact;
    }

    public Fact createTemporalFact(Object data, Defclass clazz, long id) {
        // first we clone the slots
        BaseSlot[] values = cloneAllSlots();
        // now we set the values
        for (int idx = 0; idx < values.length; idx++) {
            Object val = clazz.copySlotValue(idx, data);
            if (val == null) {
                values[idx].value = Symbol.NIL;
            } else {
                values[idx].value = val;
            }
        }
        TemporalDeffact newfact = new TemporalDeffact(this, data, values, id);
        return newfact;
    }

    /**
     * Method takes a list of Slots and creates a deffact from it.
     *
     * @param data
     * @param id
     * @return
     */
    public Fact createFact(List<?> data, long id) {
        // as the array form does: a slot the template doesn't have was dropped silently
        requireSlots(data.toArray());
        BaseSlot[] values = cloneAllSlots();
        Iterator<?> itr = data.iterator();
        while (itr.hasNext()) {
            Slot s = (Slot) itr.next();
            for (int idx = 0; idx < values.length; idx++) {
                if (values[idx].getName().equals(s.getName())) {
                    if (s.value == null) {
                        values[idx].value = Symbol.NIL;
                    } else {
                        values[idx].value = s.value;
                    }
                }
            }
        }
        Deffact newfact = new Deffact(this, null, values, id);
        // we call this to create the string used to map the fact.
        newfact.equalityIndex();
        return newfact;
    }

    public Fact createFact(Object[] data, long id) {
        BaseSlot[] values = cloneAllSlots();
        ArrayList<Slot> bslots = new ArrayList<>();
        boolean hasbinding = false;
        requireSlots(data);
        for (int idz = 0; idz < data.length; idz++) {
            Slot s = (Slot) data[idz];
            for (int idx = 0; idx < values.length; idx++) {
                if (values[idx].getName().equals(s.getName())) {
                    if (!(values[idx] instanceof MultiSlot)
                            && s.value instanceof Object[] none
                            && none.length == 0) {
                        // (x) with no value: a single slot keeps its default
                        break;
                    }
                    if (s instanceof MultiSlot multiSlot && !(s.value instanceof BoundParam)) {
                        // since the value is multislot, we have to
                        // check for boundparams
                        MultiSlot ms = multiSlot;
                        Object[] mvals = ms.getValue();
                        for (int mdx = 0; mdx < mvals.length; mdx++) {
                            if (mvals[mdx] instanceof BoundParam
                                    || mvals[mdx] instanceof FunctionParam2) {
                                bslots.add((Slot) ms.clone());
                                hasbinding = true;
                                break;
                            }
                        }
                        values[idx].value = s.value;
                    } else {
                        if (s.value == null) {
                            values[idx].value = Symbol.NIL;
                        } else if (s.value instanceof BoundParam
                                || s.value instanceof FunctionParam2) {
                            // a variable or a nested call: resolved when the fact is asserted
                            values[idx].value = s.value;
                            bslots.add((Slot) s.clone());
                            hasbinding = true;
                        } else if (values[idx] instanceof MultiSlot
                                && !(s.value instanceof Object[])) {
                            // (m a): one value is a list of one
                            values[idx].value = new Object[] {s.value};
                        } else {
                            values[idx].value = s.value;
                        }
                    }
                    break;
                }
            }
        }
        Deffact newfact = new Deffact(this, null, values, id);
        if (hasbinding) {
            Slot[] slts2 = new Slot[bslots.size()];
            newfact.boundSlots = bslots.toArray(slts2);
            newfact.hasBinding = true;
        }
        // we call this to create the string used to map the fact.
        newfact.equalityIndex();
        return newfact;
    }

    /**
     * The fact of an entry of a data file: a temporal one when it gives a temporal attribute, as
     * save-facts writes them, and an ordinary one otherwise.
     */
    public Deffact loadFact(Object[] data) {
        for (Object slot : data) {
            if (isTemporalAttribute(((Slot) slot).getName())) {
                return (Deffact) createTemporalFact(data, -1);
            }
        }
        return (Deffact) createFact(data, -1);
    }

    public Fact createTemporalFact(Object[] data, long id) {
        BaseSlot[] values = cloneAllSlots();
        long effective = 0;
        long expire = 0;
        String source = "";
        String service = "";
        int valid = 0;
        requireSlots(
                Arrays.stream(data)
                        .filter(slot -> !isTemporalAttribute(((Slot) slot).getName()))
                        .toArray());
        for (int idz = 0; idz < data.length; idz++) {
            Slot s = (Slot) data[idz];
            // check to see if the slot is a temporal fact attribute
            if (isTemporalAttribute(s.getName())) {
                if (s.getName().equals(TemporalFact.EFFECTIVE)) {
                    effective = temporalMillis(s.getValue());
                } else if (s.getName().equals(TemporalFact.EXPIRATION)) {
                    expire = temporalMillis(s.getValue());
                } else if (s.getName().equals(TemporalFact.SERVICE_TYPE)) {
                    service = String.valueOf(s.getValue());
                } else if (s.getName().equals(TemporalFact.SOURCE)) {
                    source = String.valueOf(s.getValue());
                } else if (s.getName().equals(TemporalFact.VALIDITY)) {
                    valid = (int) temporalMillis(s.getValue());
                }
            } else {
                for (int idx = 0; idx < values.length; idx++) {
                    if (values[idx].getName().equals(s.getName())) {
                        if (values[idx] instanceof MultiSlot) {
                            values[idx].value = Deffact.callValue(values[idx], s.value);
                        } else if (s.value == null) {
                            values[idx].value = Symbol.NIL;
                        } else if (!(s instanceof MultiSlot none && none.getValue().length == 0)) {
                            // (x) with no value: a single slot keeps its default
                            values[idx].value = s.value;
                        }
                    }
                }
            }
        }
        TemporalDeffact newfact = new TemporalDeffact(this, null, values, id);
        // we call this to create the string used to map the fact.
        newfact.setEffectiveTime(effective);
        newfact.setExpirationTime(expire);
        newfact.setServiceType(service);
        newfact.setSource(source);
        newfact.setValidity(valid);
        newfact.equalityIndex();
        return newfact;
    }

    /** A temporal attribute's value: epoch milliseconds as a number, or a time. */
    private static long temporalMillis(Object value) {
        if (value instanceof Number n) {
            return n.longValue();
        } else if (value instanceof java.time.Instant t) {
            return t.toEpochMilli();
        } else if (value instanceof java.util.Date d) {
            return d.getTime();
        }
        try {
            return new BigDecimal(String.valueOf(value).trim()).longValue();
        } catch (NumberFormatException e) {
            return java.time.Instant.parse(String.valueOf(value).trim()).toEpochMilli();
        }
    }

    /**
     * A fact's value for a slot declared with a type, checked as CLIPS checks it when the fact is
     * asserted: an INTEGER, SHORT or LONG slot takes a whole number, a FLOAT or DOUBLE slot a
     * number (a whole one becomes a float, 2 is 2.0), a STRING slot a string (a symbol gives its
     * text), a BOOLEAN slot TRUE or FALSE. nil, an untyped slot and the other types take anything.
     * They were not checked: abc went into an INTEGER slot and 12 became "12" in a STRING one.
     *
     * @throws IllegalArgumentException when the value does not fit
     */
    public static Object typedValue(String template, BaseSlot slot, Object value) {
        if (value == null
                || value == Symbol.NIL
                || value instanceof BoundParam
                || value instanceof FunctionParam2) {
            return value;
        }
        ValueType type = slot.getValueType();
        switch (type) {
            case INT_PRIM, SHORT_PRIM, LONG_PRIM -> {
                if (value instanceof Long
                        || value instanceof Integer
                        || value instanceof Short
                        || value instanceof Byte
                        || value instanceof java.math.BigInteger) {
                    return value;
                }
                if (value instanceof Number n) {
                    BigDecimal bd = n instanceof BigDecimal b ? b : new BigDecimal(n.toString());
                    if (bd.signum() == 0 || bd.stripTrailingZeros().scale() <= 0) {
                        return bd.setScale(0, java.math.RoundingMode.UNNECESSARY);
                    }
                }
            }
            case FLOAT_PRIM, DOUBLE_PRIM -> {
                if (value instanceof BigDecimal bd) {
                    return bd.scale() > 0 ? bd : bd.setScale(1);
                }
                if (value instanceof Double || value instanceof Float) {
                    return value;
                }
                if (value instanceof Number n) {
                    return new BigDecimal(n.toString()).setScale(1);
                }
            }
            case STRING -> {
                if (value instanceof String) {
                    return value;
                }
                if (value instanceof Symbol sym) {
                    return sym.toString();
                }
            }
            case DATE -> {
                // ISO-8601 text is a time, as the time functions read it (load-facts gave the
                // string back); anything else is kept
                if (value instanceof String || value instanceof Symbol) {
                    java.time.Instant time =
                            org.morendo.rete.functions.time.AbstractTimeFunction.parse(
                                    value.toString().trim());
                    return time != null ? time : value;
                }
                return value;
            }
            case BOOLEAN_PRIM -> {
                if (value instanceof Boolean) {
                    return value;
                }
                if ((value instanceof Symbol || value instanceof String)
                        && (value.toString().equalsIgnoreCase("true")
                                || value.toString().equalsIgnoreCase("false"))) {
                    return Boolean.valueOf(value.toString().equalsIgnoreCase("true"));
                }
            }
            default -> {
                return value;
            }
        }
        throw new IllegalArgumentException(
                "slot "
                        + slot.getName()
                        + " of template "
                        + template
                        + " takes "
                        + ConversionUtils.getTypeName(type)
                        + ", not "
                        + ConversionUtils.formatSlot(value));
    }

    /**
     * The slots of a fact as it is written: the template has each of them (one it has not used to
     * be dropped silently), none is given twice (the last one counted) and a single-field slot has
     * one value (it took several, as a list).
     */
    private void requireSlots(Object[] written) {
        Set<String> given = new HashSet<>();
        for (Object each : written) {
            Slot slot = (Slot) each;
            BaseSlot own = null;
            for (BaseSlot candidate : this.slots) {
                if (candidate.getName().equals(slot.getName())) {
                    own = candidate;
                }
            }
            if (own == null) {
                throw new IllegalArgumentException(
                        "template " + this.templateName + " has no slot named " + slot.getName());
            }
            if (!given.add(slot.getName())) {
                throw new IllegalArgumentException(
                        "slot " + slot.getName() + " of " + this.templateName + " is given twice");
            }
            if (!(own instanceof MultiSlot)
                    && slot.value instanceof Object[] values
                    && values.length > 1) {
                throw severalValues(this.templateName, slot.getName());
            }
        }
    }

    static IllegalArgumentException severalValues(String template, String slot) {
        return new IllegalArgumentException(
                "slot " + slot + " of " + template + " holds one value: a list needs a multislot");
    }

    /**
     * Whether the name is one of the attributes a temporal fact has besides its slots. A slot of
     * the template with that name comes first: (source 1) set the attribute, and the slot never.
     */
    public boolean isTemporalAttribute(String name) {
        return getSlot(name) == null
                && (name.equals(TemporalFact.EFFECTIVE)
                        || name.equals(TemporalFact.EXPIRATION)
                        || name.equals(TemporalFact.SERVICE_TYPE)
                        || name.equals(TemporalFact.SOURCE)
                        || name.equals(TemporalFact.VALIDITY));
    }

    /**
     * clone the slots
     *
     * @return
     */
    public BaseSlot[] cloneAllSlots() {
        Slot[] cloned = new Slot[this.slots.length];
        for (int idx = 0; idx < cloned.length; idx++) {
            cloned[idx] = (Slot) this.slots[idx].clone();
        }
        return cloned;
    }

    /** If any slot has a usecount greater than 0, we return true. */
    public boolean inUse() {
        for (int idx = 0; idx < this.slots.length; idx++) {
            if (this.slots[idx].getNodeCount() > 0) {
                return true;
            }
        }
        return false;
    }

    /** Method will return a string format with the ValueType type code for the slot type */
    public String toString() {
        StringBuilder buf = new StringBuilder();
        buf.append("(" + this.templateName + " ");
        for (int idx = 0; idx < this.slots.length; idx++) {
            buf.append(
                    "("
                            + this.slots[idx].getName()
                            + " (type "
                            + ConversionUtils.getTypeName(this.slots[idx].getValueType())
                            + ") ) ");
        }
        if (this.defclass != null) {
            buf.append("[" + this.defclass + "] ");
        }
        buf.append(")");
        return buf.toString();
    }

    /**
     * Method will generate a pretty printer format of the Deftemplate
     *
     * @return
     */
    public String toPPString() {
        // in the form it was written, as CLIPS prints it (it printed every slot with a Java type
        // name, [Ljava.lang.Object; for a multislot, and a distinct count, and no defaults)
        StringBuilder buf = new StringBuilder("(deftemplate " + this.templateName);
        if (this.comment != null) {
            buf.append(' ').append(ConversionUtils.quote(this.comment));
        }
        if (this.defclass != null) {
            buf.append(" ;; Java class ").append(this.defclass);
        }
        for (BaseSlot slot : this.slots) {
            boolean multi = slot instanceof MultiSlot;
            buf.append(Constants.LINEBREAK)
                    .append("   (")
                    .append(multi ? "multislot " : "slot ")
                    .append(slot.getName());
            String type = null;
            ValueType declared =
                    slot instanceof MultiSlot ms ? ms.getFieldType() : slot.getValueType();
            if (declared != ValueType.OBJECT && declared != ValueType.ARRAY) {
                type = ConversionUtils.getTypeName(declared);
                buf.append(" (type ").append(type).append(')');
            }
            Object value = slot.getDefaultValue();
            boolean given =
                    slot.hasDefault()
                            && !Symbol.isNil(value)
                            && !(value instanceof Object[] list && list.length == 0)
                            && !Evaluate.evaluateEqual(value, Slot.derivedDefault(type));
            if (given || (multi && value instanceof Object[] list && list.length > 0)) {
                buf.append(" (default ").append(ConversionUtils.formatSlot(value)).append(')');
            }
            buf.append(')');
        }
        buf.append(')');
        if (this.temporalDistance > 0) {
            buf.append(" ;; temporal distance: " + this.temporalDistance + " ms");
        }
        return buf.toString();
    }

    /** TODO - need to finish implementing this */
    public Deftemplate cloneDeftemplate() {
        Deftemplate dt = new Deftemplate(this.templateName, this.defclass, this.slots);

        return dt;
    }
}
