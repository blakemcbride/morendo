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
}
