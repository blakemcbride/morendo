package org.morendo.rete.functions;

import org.morendo.rete.BoundParam;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rete.functions.java.ClassnameResolver;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * @author Christian Ebert
 *     <p>Calls a method of a specified object.
 */
public class MemberFunction implements Function {

    /** */
    public static final String MEMBER = "member";

    public MemberFunction(ClassnameResolver classnameResolver) {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length < 2) {
            throw new IllegalArgumentException("member: expected an object and a method name");
        }
        // every argument read through the engine; the method's arguments start at the third
        // parameter (they were stored one slot off, so any call with arguments failed)
        Object o = params[0].getValue(engine, ValueType.OBJECT);
        String methodname = String.valueOf(params[1].getValue(engine, ValueType.OBJECT));
        Object[] args = new Object[params.length - 2];
        for (int idx = 2; idx < params.length; idx++) {
            args[idx - 2] =
                    org.morendo.rete.Symbol.toJava(params[idx].getValue(engine, ValueType.OBJECT));
        }
        if (o == null) {
            throw new IllegalArgumentException("member: no object to call " + methodname + " on");
        }
        Object ro;
        try {
            Method method = findMethod(o.getClass(), methodname, args);
            Object[] converted = convertArgs(method.getParameterTypes(), args);
            ro = method.invoke(o, converted);
        } catch (IllegalAccessException | NoSuchMethodException e) {
            throw new IllegalArgumentException(
                    "member: cannot call " + methodname + " on " + o.getClass().getName(), e);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(
                    "member: " + methodname + " failed: " + e.getCause(), e.getCause());
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        DefaultReturnValue rv = new DefaultReturnValue(ValueType.OBJECT, ro);
        ret.addReturnValue(rv);
        return ret;
    }

    /** A public method of that name whose parameters the arguments can be converted to. */
    private static Method findMethod(Class<?> type, String name, Object[] args)
            throws NoSuchMethodException {
        for (Method m : type.getMethods()) {
            if (m.getName().equals(name)
                    && m.getParameterCount() == args.length
                    && convertArgs(m.getParameterTypes(), args) != null) {
                return m;
            }
        }
        throw new NoSuchMethodException(name);
    }

    /**
     * The arguments converted to the parameter types (numbers narrowed), or null if they can't be.
     */
    private static Object[] convertArgs(Class<?>[] types, Object[] args) {
        Object[] out = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            Class<?> t = types[i].isPrimitive() ? box(types[i]) : types[i];
            Object a = args[i];
            if (a == null) {
                if (types[i].isPrimitive()) {
                    return null;
                }
                out[i] = null;
            } else if (t.isInstance(a)) {
                out[i] = a;
            } else if (a instanceof Number n && Number.class.isAssignableFrom(t)) {
                if (t == Integer.class) {
                    out[i] = n.intValue();
                } else if (t == Long.class) {
                    out[i] = n.longValue();
                } else if (t == Double.class) {
                    out[i] = n.doubleValue();
                } else if (t == Float.class) {
                    out[i] = n.floatValue();
                } else if (t == Short.class) {
                    out[i] = n.shortValue();
                } else if (t == Byte.class) {
                    out[i] = n.byteValue();
                } else {
                    return null;
                }
            } else if (t == String.class) {
                out[i] = a.toString();
            } else if (t == Boolean.class && a instanceof String text) {
                out[i] = Boolean.valueOf(text);
            } else {
                return null;
            }
        }
        return out;
    }

    private static Class<?> box(Class<?> p) {
        if (p == int.class) {
            return Integer.class;
        } else if (p == long.class) {
            return Long.class;
        } else if (p == double.class) {
            return Double.class;
        } else if (p == float.class) {
            return Float.class;
        } else if (p == short.class) {
            return Short.class;
        } else if (p == byte.class) {
            return Byte.class;
        } else if (p == boolean.class) {
            return Boolean.class;
        }
        return Character.class;
    }

    public String getName() {
        return MEMBER;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public ValueType getReturnType() {
        return ValueType.OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(member");
            for (int idx = 0; idx < params.length; idx++) {
                if (params[idx] instanceof BoundParam) {
                    BoundParam bp = (BoundParam) params[idx];
                    buf.append(" ?" + bp.getVariableName());
                } else if (params[idx] instanceof ValueParam) {
                    buf.append(" " + params[idx].getStringValue());
                } else {
                    buf.append(" " + params[idx].getStringValue());
                }
            }
            buf.append(")");
            return buf.toString();
        } else {
            return "(member (<literal> | <binding> | <value>)+)\n";
        }
    }
}
