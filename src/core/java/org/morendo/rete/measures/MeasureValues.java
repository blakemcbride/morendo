package org.morendo.rete.measures;

import java.math.BigDecimal;

/** Turns the slot values a measure reads into numbers. */
final class MeasureValues {

    private MeasureValues() {}

    /**
     * A slot value as a BigDecimal: a bean's Integer, Long or Double property works as well as a
     * fact's BigDecimal (the measures cast, which threw for bean values).
     */
    static BigDecimal decimal(Object value) {
        if (value instanceof BigDecimal bd) {
            return bd;
        } else if (value instanceof Long
                || value instanceof Integer
                || value instanceof Short
                || value instanceof Byte) {
            return BigDecimal.valueOf(((Number) value).longValue());
        } else if (value instanceof Number n) {
            return BigDecimal.valueOf(n.doubleValue());
        }
        try {
            return new BigDecimal(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("a measure needs a number, got " + value, e);
        }
    }
}
