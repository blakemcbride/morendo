package org.morendo.rete.functions;

import org.morendo.rete.Parameter;

/** Checks of a call's argument count, reported as CLIPS reports them. */
public final class Arguments {

    private Arguments() {}

    /**
     * @throws IllegalArgumentException when the call has fewer than {@code count} arguments
     */
    public static void atLeast(Parameter[] params, int count, String function) {
        if (params == null || params.length < count) {
            throw new IllegalArgumentException(
                    function + ": expected at least " + count + plural(count));
        }
    }

    /**
     * @throws IllegalArgumentException when the call does not have {@code count} arguments
     */
    public static void exactly(Parameter[] params, int count, String function) {
        if (params == null || params.length != count) {
            throw new IllegalArgumentException(
                    function + ": expected exactly " + count + plural(count));
        }
    }

    /**
     * A value that has to be a number, or a string holding one.
     *
     * @throws IllegalArgumentException for anything else (the message was BigDecimal's: Character a
     *     is neither a decimal digit number, decimal point, nor "e" notation exponential mark)
     */
    public static java.math.BigDecimal number(Object value) {
        if (value instanceof java.math.BigDecimal exact) {
            return exact;
        }
        try {
            return new java.math.BigDecimal(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "expected a number, got " + org.morendo.rete.ConversionUtils.formatSlot(value));
        }
    }

    private static String plural(int count) {
        return count == 1 ? " argument" : " arguments";
    }
}
