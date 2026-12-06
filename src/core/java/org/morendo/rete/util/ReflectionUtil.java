package org.morendo.rete.util;

import org.morendo.rete.Defclass;
import org.morendo.rete.functions.time.AbstractTimeFunction;

import java.lang.reflect.Method;

public class ReflectionUtil {

    public ReflectionUtil() {}

    public static Method findMethod(Defclass dfclass, String name, Object[] parameters) {
        Method m = null;
        Class<?> clazz = dfclass.getClassObject();
        Method[] methods = clazz.getMethods();
        for (int idx = 0; idx < methods.length; idx++) {
            // we loop over the methods to find a method with the same name
            if (methods[idx].getName().equals(name)) {
                Class<?>[] mparams = methods[idx].getParameterTypes();
                if (compareParameters(mparams, parameters)) {
                    m = methods[idx];
                    break;
                }
            }
        }
        return m;
    }

    public static boolean compareParameters(Class<?>[] cparams, Object[] parameters) {
        if (cparams.length == parameters.length) {
            boolean equal = true;
            for (int idx = 0; idx < cparams.length; idx++) {
                Class<?> left = cparams[idx];
                Class<?> right = (Class<?>) parameters[idx];
                if (!compareClass(left, right)) {
                    equal = false;
                    break;
                }
            }
            return equal;
        } else {
            return false;
        }
    }

    public static boolean compareClass(Class<?> left, Class<?> right) {
        boolean equal = false;
        if (left == right) {
            return true;
        } else if (left == String.class && right == Object.class) {
            return true;
        } else if (left == String[].class && right == Object[].class) {
            return true;
        }
        return equal;
    }

    /**
     * The value in the type a Java parameter or property takes: a number is narrowed or widened to
     * the numeric type if that can hold it, a symbol or any value becomes a String for a String,
     * text TRUE/FALSE a boolean, a one-character text a char, text an enum constant of that name, a
     * time or its ISO-8601 text a date or time, a list an array, a List or a Set; nil is null for
     * an object type. Other values are passed as they are. A value that cannot become the type is
     * an IllegalArgumentException.
     */
    public static Object toType(Object value, Class<?> type) {
        if (org.morendo.rete.Symbol.isNil(value)) {
            if (type.isPrimitive()) {
                throw new IllegalArgumentException("nil is not a " + type.getName());
            }
            return null;
        }
        if (value instanceof org.morendo.rete.Symbol symbol) {
            value = symbol.name();
        }
        if (type.isInstance(value)) {
            return value;
        }
        if (value instanceof Number n) {
            Object number = toNumber(n, wrapper(type));
            if (number != null) {
                return number;
            }
        }
        if (type.isArray()) {
            return toArray(value, type.getComponentType());
        }
        if (value instanceof Object[] list) {
            if (type.isAssignableFrom(java.util.ArrayList.class)) {
                return new java.util.ArrayList<>(javaValues(list));
            } else if (type.isAssignableFrom(java.util.LinkedHashSet.class)) {
                return new java.util.LinkedHashSet<>(javaValues(list));
            }
        }
        if (type.isEnum() && value instanceof CharSequence text) {
            for (Object constant : type.getEnumConstants()) {
                if (((Enum<?>) constant).name().contentEquals(text)) {
                    return constant;
                }
            }
        }
        Object time = toTime(value, type);
        if (time != null) {
            return time;
        }
        if (type == String.class) {
            return String.valueOf(value);
        }
        if ((type == boolean.class || type == Boolean.class)
                && value instanceof CharSequence text
                && (text.toString().equalsIgnoreCase("true")
                        || text.toString().equalsIgnoreCase("false"))) {
            return Boolean.valueOf(text.toString());
        }
        if ((type == char.class || type == Character.class)
                && value instanceof CharSequence text
                && text.length() == 1) {
            return text.charAt(0);
        }
        if (type.isPrimitive() && wrapper(type).isInstance(value)) {
            return value;
        }
        if (value instanceof CharSequence text
                && (type.isPrimitive() || Number.class.isAssignableFrom(type))) {
            try {
                return toType(new java.math.BigDecimal(text.toString().trim()), type);
            } catch (NumberFormatException e) {
                // not a number: reported below
            }
        }
        throw new IllegalArgumentException(
                "cannot pass "
                        + value
                        + " ("
                        + value.getClass().getSimpleName()
                        + ") as a "
                        + type.getName());
    }

    /**
     * A number in a numeric type; null when the type is not one. A number the type cannot hold is
     * an error: it used to be cut off (5.7 gave the int 5, 300 the byte 44).
     */
    private static Object toNumber(Number n, Class<?> type) {
        if (type == Double.class || type == Float.class) {
            boolean isDouble = type == Double.class;
            double d = isDouble ? n.doubleValue() : n.floatValue();
            boolean finite =
                    !(n instanceof Double || n instanceof Float)
                            || Double.isFinite(n.doubleValue());
            if (finite && Double.isInfinite(d)) {
                throw new IllegalArgumentException(n + " is too large for a " + name(type));
            }
            return isDouble ? (Object) d : (Object) n.floatValue();
        } else if (type == Object.class || type == Number.class) {
            return n;
        } else if (!isNumeric(type)) {
            return null;
        }
        try {
            java.math.BigDecimal exact = new java.math.BigDecimal(n.toString());
            if (type == java.math.BigDecimal.class) {
                return exact;
            } else if (type == java.math.BigInteger.class) {
                return exact.toBigIntegerExact();
            } else if (type == Integer.class) {
                return exact.intValueExact();
            } else if (type == Long.class) {
                return exact.longValueExact();
            } else if (type == Short.class) {
                return exact.shortValueExact();
            }
            return exact.byteValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new IllegalArgumentException(n + " is not a value of type " + name(type), e);
        }
    }

    /** A wrapper type by the name of its primitive type. */
    private static String name(Class<?> type) {
        return java.lang.invoke.MethodType.methodType(type).unwrap().returnType().getSimpleName();
    }

    /** A list as an array of the type, each field converted; another value as its only element. */
    private static Object toArray(Object value, Class<?> component) {
        Object[] fields =
                value instanceof Object[] list
                        ? list
                        : value instanceof java.util.Collection<?> c
                                ? c.toArray()
                                : new Object[] {value};
        Object array = java.lang.reflect.Array.newInstance(component, fields.length);
        for (int idx = 0; idx < fields.length; idx++) {
            java.lang.reflect.Array.set(array, idx, toType(fields[idx], component));
        }
        return array;
    }

    private static java.util.List<Object> javaValues(Object[] list) {
        return java.util.Arrays.asList((Object[]) org.morendo.rete.Symbol.toJava(list));
    }

    /**
     * A time, or the ISO-8601 text of one, as one of the types that hold a time; null when the type
     * is not one of them or the value not a time.
     */
    private static Object toTime(Object value, Class<?> type) {
        if (type == java.time.LocalDate.class && value instanceof CharSequence text) {
            try {
                return java.time.LocalDate.parse(text);
            } catch (java.time.format.DateTimeParseException e) {
                // perhaps a date and time, below
            }
        }
        java.time.Instant instant =
                value instanceof CharSequence text
                        ? AbstractTimeFunction.parse(text.toString())
                        : org.morendo.rete.Evaluate.isTemporal(value)
                                ? java.time.Instant.ofEpochMilli(
                                        org.morendo.rete.Evaluate.temporalMillis(value))
                                : null;
        if (instant == null) {
            return null;
        }
        java.time.ZonedDateTime zoned = instant.atZone(java.time.ZoneId.systemDefault());
        if (type == java.time.Instant.class) {
            return value instanceof java.time.Instant ? value : instant;
        } else if (type == java.util.Date.class) {
            return java.util.Date.from(instant);
        } else if (type == java.util.Calendar.class) {
            return java.util.GregorianCalendar.from(zoned);
        } else if (type == java.time.ZonedDateTime.class) {
            return zoned;
        } else if (type == java.time.OffsetDateTime.class) {
            return zoned.toOffsetDateTime();
        } else if (type == java.time.LocalDateTime.class) {
            return zoned.toLocalDateTime();
        } else if (type == java.time.LocalDate.class) {
            return zoned.toLocalDate();
        }
        return null;
    }

    /** Whether toType can turn the value into the type. */
    public static boolean convertible(Object value, Class<?> type) {
        try {
            toType(value, type);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** The wrapper class of a primitive type. */
    public static Class<?> wrapper(Class<?> type) {
        if (type == int.class) {
            return Integer.class;
        } else if (type == long.class) {
            return Long.class;
        } else if (type == double.class) {
            return Double.class;
        } else if (type == float.class) {
            return Float.class;
        } else if (type == short.class) {
            return Short.class;
        } else if (type == byte.class) {
            return Byte.class;
        } else if (type == boolean.class) {
            return Boolean.class;
        } else if (type == char.class) {
            return Character.class;
        }
        return type;
    }

    /**
     * What passing the value as a parameter of the type costs: 0 when it already is one, more for a
     * conversion (a number to another numeric type, text to a number), -1 when it cannot be passed.
     * A number with a fraction is never passed as an integral type.
     */
    public static int cost(Object value, Class<?> type) {
        if (org.morendo.rete.Symbol.isNil(value)) {
            return type.isPrimitive() ? -1 : 0;
        }
        if (value instanceof org.morendo.rete.Symbol symbol) {
            value = symbol.name();
        }
        Class<?> boxed = wrapper(type);
        if (boxed.isInstance(value)) {
            return 0;
        }
        if (value instanceof Number n && isNumeric(boxed)) {
            boolean integral = isIntegral(n);
            boolean integralType =
                    boxed == Integer.class
                            || boxed == Long.class
                            || boxed == Short.class
                            || boxed == Byte.class
                            || boxed == java.math.BigInteger.class;
            if (integralType) {
                // and one too large for the type
                return integral && convertible(value, type) ? 1 : -1;
            }
            return integral ? 2 : 1;
        }
        if ((boxed == Boolean.class || boxed == Character.class || isNumeric(boxed))
                && value instanceof CharSequence) {
            return convertible(value, type) ? 3 : -1;
        }
        if (type == String.class || type == CharSequence.class) {
            return 4;
        }
        // text as an enum constant or a time, a time as another type of time, a list as an array or
        // collection; a single value is not passed as a list
        if (type != Object.class
                && (value instanceof Object[] || !type.isArray())
                && !(value instanceof Number)
                && convertible(value, type)) {
            return 5;
        }
        return -1;
    }

    private static boolean isNumeric(Class<?> boxed) {
        return boxed == Integer.class
                || boxed == Long.class
                || boxed == Double.class
                || boxed == Float.class
                || boxed == Short.class
                || boxed == Byte.class
                || boxed == java.math.BigDecimal.class
                || boxed == java.math.BigInteger.class;
    }

    private static boolean isIntegral(Number n) {
        if (n instanceof java.math.BigDecimal bd) {
            return bd.signum() == 0 || bd.stripTrailingZeros().scale() <= 0;
        }
        if (n instanceof Double || n instanceof Float) {
            double d = n.doubleValue();
            return d == Math.rint(d) && !Double.isInfinite(d);
        }
        return true;
    }

    /**
     * The method or constructor among the candidates whose parameters take the arguments at the
     * lowest cost; null when none takes them.
     */
    public static <T extends java.lang.reflect.Executable> T bestMatch(
            java.util.List<T> candidates, Object[] args) {
        T best = null;
        int bestCost = Integer.MAX_VALUE;
        for (T e : candidates) {
            Class<?>[] types = e.getParameterTypes();
            if (types.length != args.length) {
                continue;
            }
            int total = 0;
            for (int i = 0; i < types.length && total >= 0; i++) {
                int c = cost(args[i], types[i]);
                total = c < 0 ? -1 : total + c;
            }
            if (total >= 0 && total < bestCost) {
                best = e;
                bestCost = total;
            }
        }
        return best;
    }

    /** The arguments converted to the parameter types of the method or constructor. */
    public static Object[] convertArgs(java.lang.reflect.Executable e, Object[] args) {
        Class<?>[] types = e.getParameterTypes();
        Object[] out = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            out[i] = toType(args[i], types[i]);
        }
        return out;
    }

    /**
     * The same method as declared by a public, exported type, so it can be invoked on an instance
     * of a class that is not public itself (the list List.of returns, ...).
     */
    public static Method accessible(Method m, Class<?> start) {
        java.util.ArrayDeque<Class<?>> todo = new java.util.ArrayDeque<>();
        todo.add(start);
        while (!todo.isEmpty()) {
            Class<?> k = todo.poll();
            if (java.lang.reflect.Modifier.isPublic(k.getModifiers())
                    && k.getModule().isExported(k.getPackageName())) {
                try {
                    return k.getMethod(m.getName(), m.getParameterTypes());
                } catch (NoSuchMethodException e) {
                    // look further up
                }
            }
            if (k.getSuperclass() != null) {
                todo.add(k.getSuperclass());
            }
            todo.addAll(java.util.Arrays.asList(k.getInterfaces()));
        }
        return m;
    }
}
