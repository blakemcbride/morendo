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

import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * @author Peter Lin AbstractParam provides the common implementation of Parameter interface.
 */
public abstract sealed class AbstractParam implements Parameter
        permits ValueParam,
                BoundParam,
                FunctionParam,
                FunctionParam2,
                SlotParam,
                StringParam,
                ShellBoundParam {
    /** */
    protected boolean objBinding = false;

    /** get the value type */
    public abstract ValueType getValueType();

    /** Get the value of the given slot */
    public abstract Object getValue();

    /** reset sets the Fact handle to null */
    public abstract void reset();

    /** subclasses have to implement the method */
    public boolean isObjectBinding() {
        return this.objBinding;
    }

    /**
     * The value the typed getters below read, computed once per call: {@link #getValue()}, or for a
     * function call the first value it returns (see {@link FunctionParam2}).
     */
    protected Object scalarValue() {
        return getValue();
    }

    /**
     * the implementation will check if the value is a String. if it is, it casts the object to a
     * String, otherwise it calls the object's toString() method.
     */
    public String getStringValue() {
        Object value = scalarValue();
        if (value instanceof Number number) {
            // a float as CLIPS prints it (6.0, not 6.00; 1e+20, not 1E+20)
            return ConversionUtils.formatNumber(number);
        }
        return value != null ? value.toString() : "";
    }

    // --- methods for getting the value --- //

    /** */
    public boolean getBooleanValue() throws ClassCastException {
        Object value = scalarValue();
        if (value != null && !(value instanceof Boolean)) {
            return Boolean.parseBoolean(value.toString());
        } else {
            return ((Boolean) value).booleanValue();
        }
    }

    private static Number number(Object value) throws NumberFormatException {
        if (value != null && !(value instanceof Number)) {
            throw new NumberFormatException("Value is not a number");
        }
        return (Number) value;
    }

    public int getIntValue() throws NumberFormatException {
        return number(scalarValue()).intValue();
    }

    public short getShortValue() throws NumberFormatException {
        return number(scalarValue()).shortValue();
    }

    public long getLongValue() throws NumberFormatException {
        return number(scalarValue()).longValue();
    }

    public float getFloatValue() throws NumberFormatException {
        return number(scalarValue()).floatValue();
    }

    public double getDoubleValue() throws NumberFormatException {
        return number(scalarValue()).doubleValue();
    }

    public BigInteger getBigIntegerValue() throws NumberFormatException {
        Object value = scalarValue();
        if (value instanceof BigInteger big) {
            return big;
        } else {
            return new BigInteger(value.toString());
        }
    }

    public BigDecimal getBigDecimalValue() throws NumberFormatException {
        Object value = scalarValue();
        if (value instanceof BigDecimal big) {
            return big;
        } else {
            return new BigDecimal(value.toString());
        }
    }
}
