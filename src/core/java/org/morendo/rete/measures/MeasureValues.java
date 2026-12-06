package org.morendo.rete.measures;

import org.morendo.rete.CubeBinding;
import org.morendo.rete.Fact;
import org.morendo.rete.Index;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** Turns the slot values a measure reads into numbers. */
final class MeasureValues {

    private MeasureValues() {}

    /**
     * A slot value as a BigDecimal: a bean's Integer, Long or Double property works as well as a
     * fact's BigDecimal (the measures cast, which threw for bean values). Null for what is no
     * number.
     */
    private static BigDecimal decimal(Object value) {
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
            return value == null ? null : new BigDecimal(value.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * The numbers a measure is computed from: the rows' values without the unset ones, which count
     * for nothing, as in SQL. (The average divided by the number of rows, and min, max, median and
     * the percentiles failed on nil.)
     */
    static List<BigDecimal> of(Object[] rows, CubeBinding binding) {
        List<BigDecimal> values = new ArrayList<>();
        if (rows != null) {
            for (Object row : rows) {
                Fact fact = ((Index) row).getFacts()[binding.getLeftRow()];
                BigDecimal number = decimal(fact.getSlotValue(binding.getLeftIndex()));
                if (number != null) {
                    values.add(number);
                }
            }
        }
        return values;
    }

    static BigDecimal average(List<BigDecimal> values) {
        return values.isEmpty()
                ? BigDecimal.ZERO
                : values.stream()
                        .reduce(BigDecimal.ZERO, BigDecimal::add)
                        .divide(new BigDecimal(values.size()), 30, RoundingMode.DOWN);
    }

    /**
     * The nearest-rank percentile of sorted values: the value at rank ceil(n * percent / 100).
     * (int) (n * .9) was one rank high: the 90th percentile of 1..10 was 10.
     */
    static BigDecimal percentile(List<BigDecimal> sorted, int percent) {
        if (sorted.isEmpty()) {
            return BigDecimal.ZERO;
        }
        int rank = (sorted.size() * percent + 99) / 100;
        return sorted.get(Math.max(rank, 1) - 1);
    }
}
