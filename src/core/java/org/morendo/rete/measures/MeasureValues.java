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
        // a Double by its shortest text, 0.1 as 0.1: new BigDecimal(double) gave every bit of
        // the binary value, and a BigDecimal went through double as well (it is a Number)
        if (value instanceof BigDecimal bd) {
            return bd;
        } else if (value instanceof java.math.BigInteger bi) {
            return new BigDecimal(bi);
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

    /** A number slot's exact value, or null for anything else, which the measures skip. */
    static BigDecimal number(Object value) {
        return value instanceof Number ? decimal(value) : null;
    }

    /**
     * The nearest-rank percentile of sorted values: the value at rank ceil(n * percent / 100).
     * (int) (n * .9) was one rank high: the 90th percentile of 1..10 was 10.
     */
    static BigDecimal percentile(java.util.List<BigDecimal> sorted, int percent) {
        if (sorted.isEmpty()) {
            return BigDecimal.ZERO;
        }
        int rank = (sorted.size() * percent + 99) / 100;
        return sorted.get(Math.max(rank, 1) - 1);
    }
}
