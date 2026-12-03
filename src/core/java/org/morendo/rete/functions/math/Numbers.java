package org.morendo.rete.functions.math;

import org.morendo.rete.Constants;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ValueType;

import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * Reads the numeric arguments of the math functions. A value may be a literal, a variable, a call
 * or a bean property, so it arrives as a BigDecimal, an Integer, a Long, a Double or text; nil or a
 * value that is not a number is an error naming the function (it used to be a ClassCastException or
 * a NullPointerException).
 */
final class Numbers {

    private Numbers() {}

    static BigDecimal of(Rete engine, Parameter param, String function) {
        return toBigDecimal(param.getValue(engine, ValueType.OBJECT), function);
    }

    static BigDecimal toBigDecimal(Object value, String function) {
        if (value instanceof BigDecimal bd) {
            return bd;
        } else if (value instanceof BigInteger bi) {
            return new BigDecimal(bi);
        } else if (value instanceof Long
                || value instanceof Integer
                || value instanceof Short
                || value instanceof Byte) {
            return BigDecimal.valueOf(((Number) value).longValue());
        } else if (value instanceof Number n) {
            return finite(n.doubleValue(), function);
        } else if (value == null || Constants.NIL_SYMBOL.equals(value)) {
            throw new IllegalArgumentException(function + ": expected a number, got nil");
        }
        try {
            return new BigDecimal(value.toString().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(function + ": expected a number, got " + value);
        }
    }

    /**
     * A double result as a number; NaN and infinity are errors, since a number cannot hold them.
     */
    static BigDecimal finite(double value, String function) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            throw new IllegalArgumentException(
                    function + ": the result is not a finite number (" + value + ")");
        }
        return BigDecimal.valueOf(value);
    }
}
