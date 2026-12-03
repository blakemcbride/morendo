package org.morendo.rete.functions.bit;

import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ValueType;

import java.math.BigDecimal;

/** Reads the integer arguments of the bit functions: literals, variables and calls alike. */
final class Bits {

    private Bits() {}

    static long of(Rete engine, Parameter param, String function) {
        Object value = param.getValue(engine, ValueType.OBJECT);
        try {
            if (value instanceof BigDecimal bd) {
                return bd.longValueExact();
            } else if (value instanceof Number n) {
                return n.longValue();
            } else if (value != null) {
                return new BigDecimal(value.toString().trim()).longValueExact();
            }
        } catch (NumberFormatException | ArithmeticException e) {
            // reported below
        }
        throw new IllegalArgumentException(function + ": expected an integer, got " + value);
    }
}
