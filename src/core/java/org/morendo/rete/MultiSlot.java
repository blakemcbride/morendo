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
package org.morendo.rete;

/**
 * @author Peter Lin
 *     <p>MultiSlot always returns ValueType.ARRAY. It is the class for array types.
 */
public class MultiSlot extends Slot {

    /** */
    private static final long serialVersionUID = 1L;

    protected ValueType type = ValueType.ARRAY;

    /** */
    public MultiSlot() {
        super();
        // a multislot holds no value until one is given: the empty list, as in CLIPS (it was the
        // list of one string "nil")
        this.value = new Object[0];
    }

    public MultiSlot(String name) {
        this.name = name;
        this.value = new Object[0];
    }

    public MultiSlot(String name, Object[] value) {
        this.name = name;
        this.value = value;
    }

    public void setValue(Object[] val) {
        this.value = val;
    }

    public Object[] getValue() {
        if (this.value instanceof Object[] list) {
            return list;
        }
        // nil, or a single value stored without its list (it used to throw ClassCastException)
        return new Object[] {this.value};
    }

    /**
     * In some cases, a deftemplate can be define with a default value.
     *
     * @param value
     */
    public void setDefaultValue(Object[] value) {
        this.value = value;
    }

    /**
     * We override the base implementation and do nothing, since a multislot is an object array.
     * That means it is an array type
     */
    public void setValueType(ValueType type) {}

    /** The type of each field, from (type ...); OBJECT when none was declared. */
    private ValueType fieldType = ValueType.OBJECT;

    public void setFieldType(ValueType type) {
        this.fieldType = type;
    }

    public ValueType getFieldType() {
        return this.fieldType;
    }

    /** Always return ARRAY_TYPE if asked */
    public ValueType getValueType() {
        return ValueType.ARRAY;
    }

    public String valueToString() {
        return this.value.toString();
    }

    /**
     * we have to calculate the value hash, for the equalityIndex
     *
     * @return
     */
    public int valueHash() {
        int hash = 0;
        if (!Symbol.isNil(this.value)) {
            if (this.value instanceof Object[]) {
                Object[] val = (Object[]) this.value;
                for (int idx = 0; idx < val.length; idx++) {
                    // a null element (a bean's String[]) hashes as 0 instead of throwing
                    hash += java.util.Objects.hashCode(val[idx]);
                }
            } else if (this.value != null) {
                hash = this.value.hashCode();
            }
        }
        return hash;
    }

    /** method returns a clone and set id, name and value. */
    public Object clone() {
        MultiSlot newms = new MultiSlot();
        newms.setId(this.getId());
        newms.setName(this.getName());
        newms.setValue(this.getValue());
        newms.fieldType = this.fieldType;
        return newms;
    }
}
