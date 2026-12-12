/*
 * Copyright 2002-2008 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.rete;

import java.math.BigInteger;
import java.time.Instant;
import java.util.Calendar;
import java.util.Date;

/**
 * Compares slot values for the alpha and join nodes.
 *
 * <p>Rules of comparison: NIL equals null and nothing else; strings, symbols and booleans compare
 * by their text (a symbol equals the string of its text, a boolean against a string compares
 * "true"/"false"); numbers compare as longs when both are integral and as doubles otherwise, and
 * compare equal to a string holding their text; instants, dates and calendars compare by epoch
 * millisecond, also against numbers; lists compare field by field; anything else falls back to
 * equals(). Ordering is defined for numbers and temporal values only.
 */
public class Evaluate {

    public static boolean evaluate(Operator operator, Object left, Object right) {
        return switch (operator) {
            case EQUAL -> evaluateEqual(left, right);
            case NOTEQUAL -> evaluateNotEqual(left, right);
            case LESS -> evaluateLess(left, right);
            case LESSEQUAL -> evaluateLessEqual(left, right);
            case GREATER -> evaluateGreater(left, right);
            case GREATEREQUAL -> evaluateGreaterEqual(left, right);
            case NILL -> evaluateNull(left, right);
            default -> false;
        };
    }

    /** The key of nil (and of no value): equal to itself only. */
    private static final Object NIL_KEY =
            new Object() {
                @Override
                public String toString() {
                    return "nil";
                }
            };

    /**
     * The value two slot values are compared by, and hashed by in join and type-node indexes, so
     * that a hashed lookup finds exactly what {@link #evaluateEqual} accepts. Numbers with an
     * integral value are Longs, other numbers Doubles (1, 1.0 and an Integer from a bean are one
     * key), a float counting by its decimal text (0.1f is 0.1); TRUE and FALSE, as booleans or as
     * text in any case, are the text TRUE and FALSE; an enum constant is its name and a char its
     * text; dates are their epoch millisecond; nil and null are one key; anything else is itself.
     */
    public static Object key(Object value) {
        return switch (value) {
            case null -> NIL_KEY;
            // a symbol matches the string of its text, so (name iceman) matches a bean's
            // "iceman"; eq tells them apart
            case Symbol s -> key(s.name());
            case String s when s.equals(Constants.NIL_SYMBOL) -> NIL_KEY;
            case String s when s.equalsIgnoreCase("true") -> "TRUE";
            case String s when s.equalsIgnoreCase("false") -> "FALSE";
            case String s -> s;
            case Boolean b -> b ? "TRUE" : "FALSE";
            case Number n -> numberKey(n);
            // a bean's enum constant is the word it is written as, a char its character
            case Enum<?> e -> key(e.name());
            case Character c -> key(c.toString());
            case Object o when isTemporal(o) -> temporalMillis(o);
            case Object o when o.getClass().isArray() -> listKey(o);
            // a fact address is the fact, whichever object holds it (modify replaces the object
            // and keeps the id)
            case Fact f -> new FactKey(f.base().getFactId());
            default -> value;
        };
    }

    /** A fact in {@link #key}: its id. */
    private record FactKey(long id) {}

    /** A list compares field by field: its key is the list of the fields' keys. */
    private static Object listKey(Object array) {
        int length = java.lang.reflect.Array.getLength(array);
        java.util.List<Object> keys = new java.util.ArrayList<>(length);
        for (int idx = 0; idx < length; idx++) {
            keys.add(key(java.lang.reflect.Array.get(array, idx)));
        }
        return keys;
    }

    private static Object numberKey(Number n) {
        if (isIntegral(n) && !(n instanceof BigInteger)) {
            return n.longValue();
        }
        java.math.BigDecimal bd =
                n instanceof java.math.BigDecimal decimal
                        ? decimal
                        : n instanceof BigInteger big ? new java.math.BigDecimal(big) : null;
        if (bd != null) {
            java.math.BigDecimal stripped = bd.stripTrailingZeros();
            // a whole number that fits a long keys as a long, as a Long of that value does (19
            // digits keyed as a double, so 10^18 never matched a bean's long)
            if (stripped.scale() <= 0 && stripped.precision() - stripped.scale() <= 19) {
                BigInteger whole = stripped.toBigIntegerExact();
                if (whole.bitLength() < 64) {
                    return whole.longValue();
                }
            }
            // the double of that value when there is one, so 0.5 is a bean's 0.5; else the
            // number itself. (Every other number keyed as its nearest double: 1e400 and 1e401,
            // both infinity, were equal, and so were two numbers apart past the 17th digit,
            // though < told them apart.)
            double d = bd.doubleValue();
            if (Double.isFinite(d) && java.math.BigDecimal.valueOf(d).compareTo(bd) == 0) {
                return d;
            }
            return stripped;
        }
        double d = toDouble(n);
        if (d == Math.rint(d) && Math.abs(d) < 9.0e18) {
            return (long) d;
        }
        return d;
    }

    /**
     * A number as a double; a float by its decimal text, or the 0.1 of a bean's float property
     * (0.10000000149 as a double) would not be 0.1.
     */
    private static double toDouble(Number n) {
        return n instanceof Float ? Double.parseDouble(n.toString()) : n.doubleValue();
    }

    /**
     * A slot value's identity for duplicate facts and for a modify that changes nothing: as in
     * CLIPS, an integer and a float are different values whatever their numbers, but the same
     * number is the same value whatever its Java type or decimal scale (3 and the Integer 3, 2.5
     * and 2.50); text keeps a string and a symbol apart, and a list compares field by field. nil
     * and an unset value are one.
     */
    public static Object factKey(Object value) {
        return switch (value) {
            case null -> NIL_KEY;
            case Symbol s when s.equals(Symbol.NIL) -> NIL_KEY;
            case Double d ->
                    new NumberKey(true, java.math.BigDecimal.valueOf(d).stripTrailingZeros());
            case Float f ->
                    new NumberKey(
                            true, new java.math.BigDecimal(f.toString()).stripTrailingZeros());
            case java.math.BigDecimal bd -> new NumberKey(bd.scale() > 0, bd.stripTrailingZeros());
            case Enum<?> e -> Symbol.of(e.name());
            case Character c -> Symbol.of(c.toString());
            case Number n when isIntegral(n) ->
                    new NumberKey(false, new java.math.BigDecimal(n.toString()));
            case Object[] list -> {
                java.util.List<Object> keys = new java.util.ArrayList<>(list.length);
                for (Object item : list) {
                    keys.add(factKey(item));
                }
                yield keys;
            }
            default -> value;
        };
    }

    /** A number in {@link #factKey}: the value stripped of trailing zeros, and its type. */
    private record NumberKey(boolean isFloat, java.math.BigDecimal value) {
        NumberKey {
            // 0.0 and 0E+1 strip to different scales
            if (value.signum() == 0) {
                value = java.math.BigDecimal.ZERO;
            }
        }
    }

    /** Whether two values are equal; symmetric, and consistent with {@link #key}. */
    public static boolean evaluateEqual(Object left, Object right) {
        return key(left).equals(key(right));
    }

    /**
     * The test of eq and neq: as {@link #evaluateEqual}, except that a string never equals a symbol
     * (TRUE, FALSE and nil are symbols), as in CLIPS: {@code (eq red "red")} is false. Patterns
     * still match a symbol against the string of its text.
     */
    public static boolean evaluateEq(Object left, Object right) {
        if ((left instanceof String) != (right instanceof String)
                && (isLexeme(left) || isLexeme(right))) {
            return false;
        }
        // text exactly: patterns take "true" in any case for TRUE (a Java boolean's text), eq
        // does not ((eq "true" "TRUE") and (eq True TRUE) were TRUE)
        if (isText(left) && isText(right)) {
            return text(left).equals(text(right));
        }
        return evaluateEqual(left, right);
    }

    private static boolean isText(Object value) {
        return value instanceof String || value instanceof Symbol || value instanceof Boolean;
    }

    /** The text eq compares: a boolean as the symbol TRUE or FALSE. */
    private static String text(Object value) {
        if (value instanceof Boolean b) {
            return b ? "TRUE" : "FALSE";
        }
        return value instanceof Symbol s ? s.name() : (String) value;
    }

    private static boolean isLexeme(Object value) {
        return value == null
                || value instanceof String
                || value instanceof Symbol
                || value instanceof Boolean;
    }

    public static boolean evaluateNotEqual(Object left, Object right) {
        return !evaluateEqual(left, right);
    }

    public static boolean evaluateLess(Object left, Object right) {
        return order(Operator.LESS, left, right);
    }

    public static boolean evaluateLessEqual(Object left, Object right) {
        return order(Operator.LESSEQUAL, left, right);
    }

    public static boolean evaluateGreater(Object left, Object right) {
        return order(Operator.GREATER, left, right);
    }

    public static boolean evaluateGreaterEqual(Object left, Object right) {
        return order(Operator.GREATEREQUAL, left, right);
    }

    public static boolean evaluateNull(Object left, Object right) {
        return right == null;
    }

    public static boolean evaluateStringEqual(String left, Object right) {
        return evaluateEqual(left, right);
    }

    public static boolean evaluateBooleanEqual(Boolean left, Object right) {
        return evaluateEqual(left, right);
    }

    public static boolean evaluateBooleanNotEqual(Boolean left, Object right) {
        return evaluateNotEqual(left, right);
    }

    private static boolean order(Operator operator, Object left, Object right) {
        return switch (left) {
            case Number n -> compare(operator, n, right);
            case Object o when isTemporal(o) -> compareMillis(operator, temporalMillis(o), right);
            case null, default -> false;
        };
    }

    /**
     * Compares a number with a right-hand value that must also be a number: exactly as longs when
     * both are integral, as doubles when a floating-point or decimal value is involved.
     */
    private static boolean compare(Operator operator, Number left, Object right) {
        if (!(right instanceof Number r)) {
            return false;
        }
        if (isIntegral(left)
                && isIntegral(r)
                && !(left instanceof BigInteger)
                && !(r instanceof BigInteger)) {
            return test(operator, Long.compare(left.longValue(), r.longValue()));
        }
        // exactly when both are finite: as doubles 9007199254740993 was not greater than
        // 9007199254740992, and a BigInteger was cut to a long
        java.math.BigDecimal a = exact(left);
        java.math.BigDecimal b = exact(r);
        if (a != null && b != null) {
            return test(operator, a.compareTo(b));
        }
        double l = left.doubleValue();
        double d = r.doubleValue();
        return switch (operator) {
            case EQUAL -> l == d;
            case NOTEQUAL -> l != d;
            case LESS -> l < d;
            case LESSEQUAL -> l <= d;
            case GREATER -> l > d;
            case GREATEREQUAL -> l >= d;
            default -> false;
        };
    }

    /** A number as a BigDecimal (a double by its decimal text), or null for NaN and infinity. */
    private static java.math.BigDecimal exact(Number n) {
        if (n instanceof java.math.BigDecimal bd) {
            return bd;
        } else if (n instanceof BigInteger bi) {
            return new java.math.BigDecimal(bi);
        } else if (n instanceof Double || n instanceof Float) {
            double d = toDouble(n);
            return Double.isFinite(d) ? java.math.BigDecimal.valueOf(d) : null;
        } else if (isIntegral(n)) {
            return java.math.BigDecimal.valueOf(n.longValue());
        }
        double d = n.doubleValue();
        return Double.isFinite(d) ? java.math.BigDecimal.valueOf(d) : null;
    }

    private static boolean isIntegral(Number n) {
        return n instanceof Integer
                || n instanceof Long
                || n instanceof Short
                || n instanceof Byte
                || n instanceof BigInteger;
    }

    /** Applies an operator to the sign of a comparison result. */
    private static boolean test(Operator operator, int comparison) {
        return switch (operator) {
            case EQUAL -> comparison == 0;
            case NOTEQUAL -> comparison != 0;
            case LESS -> comparison < 0;
            case LESSEQUAL -> comparison <= 0;
            case GREATER -> comparison > 0;
            case GREATEREQUAL -> comparison >= 0;
            default -> false;
        };
    }

    // ---------------------------------------------------------------- temporal values

    /**
     * True for the values a DATE slot or a time function may hold: an Instant, or a legacy Date or
     * Calendar from a bean.
     */
    public static boolean isTemporal(Object value) {
        return value instanceof Instant || value instanceof Date || value instanceof Calendar;
    }

    /** Epoch milliseconds of a temporal value or a number; Long.MIN_VALUE for anything else. */
    public static long temporalMillis(Object value) {
        return switch (value) {
            case Instant i -> i.toEpochMilli();
            case Date d -> d.getTime();
            case Calendar c -> c.getTimeInMillis();
            case Number n -> n.longValue();
            case null, default -> Long.MIN_VALUE;
        };
    }

    private static boolean compareMillis(Operator operator, long left, Object right) {
        return (isTemporal(right) || right instanceof Number)
                && test(operator, Long.compare(left, temporalMillis(right)));
    }

    public static boolean evaluateDateEqual(long left, Object right) {
        return compareMillis(Operator.EQUAL, left, right);
    }

    public static boolean evaluateDateNotEqual(long left, Object right) {
        return compareMillis(Operator.NOTEQUAL, left, right);
    }

    public static boolean evaluateDateLess(long left, Object right) {
        return compareMillis(Operator.LESS, left, right);
    }

    public static boolean evaluateDateLessEqual(long left, Object right) {
        return compareMillis(Operator.LESSEQUAL, left, right);
    }

    public static boolean evaluateDateGreater(long left, Object right) {
        return compareMillis(Operator.GREATER, left, right);
    }

    public static boolean evaluateDateGreaterEqual(long left, Object right) {
        return compareMillis(Operator.GREATEREQUAL, left, right);
    }

    // ---------------------------------------------------------------- facts

    /** True when both arrays hold the same fact instances in the same order. */
    public static boolean factsEqual(Fact[] left, Fact[] right) {
        if (left == right) {
            return true;
        }
        if (left.length != right.length) {
            return false;
        }
        for (int i = 0; i < left.length; i++) {
            if (left[i] != right[i]) {
                return false;
            }
        }
        return true;
    }
}
