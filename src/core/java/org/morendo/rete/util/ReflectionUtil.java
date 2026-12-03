package org.morendo.rete.util;

import org.morendo.rete.Defclass;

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
     * the numeric type, a symbol or any value becomes a String for a String, text TRUE/FALSE a
     * boolean, a one-character text a char; nil is null for an object type. Other values are passed
     * as they are. A value that cannot become the type is an IllegalArgumentException.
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
            if (type == int.class || type == Integer.class) {
                return n.intValue();
            } else if (type == long.class || type == Long.class) {
                return n.longValue();
            } else if (type == double.class || type == Double.class) {
                return n.doubleValue();
            } else if (type == float.class || type == Float.class) {
                return n.floatValue();
            } else if (type == short.class || type == Short.class) {
                return n.shortValue();
            } else if (type == byte.class || type == Byte.class) {
                return n.byteValue();
            } else if (type == java.math.BigDecimal.class) {
                return new java.math.BigDecimal(n.toString());
            } else if (type == java.math.BigInteger.class) {
                return new java.math.BigDecimal(n.toString()).toBigInteger();
            } else if (type == Object.class || type == Number.class) {
                return n;
            }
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
                return integral ? 1 : -1;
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
