package org.morendo.rete.functions.list;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

public class BottomFunction implements Function {

    /** */
    public static final String BOTTOM = "bottom";

    public BottomFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length != 2) {
            throw new IllegalArgumentException(getName() + ": expected 2 arguments");
        }
        // the count is read through the engine; a list of query tuples or an array
        int count = Lists.index(engine, params[0]);
        if (count < 0) {
            throw new IllegalArgumentException(getName() + ": the count must not be negative");
        }
        Object rl = params[1].getValue(engine, ValueType.OBJECT);
        if (rl instanceof java.util.List<?> list) {
            rl =
                    new java.util.ArrayList<Object>(
                            list.subList(Math.max(0, list.size() - count), list.size()));
        } else if (rl instanceof Object[] array) {
            java.util.List<Object> list = java.util.Arrays.asList(array);
            rl = list.subList(Math.max(0, list.size() - count), list.size()).toArray();
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(
                new DefaultReturnValue(
                        rl instanceof Object[] ? ValueType.ARRAY : ValueType.LIST, rl));
        return ret;
    }

    public String getName() {
        return BOTTOM;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class, ValueParam.class};
    }

    public ValueType getReturnType() {
        return ValueType.LIST;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(bottom <number> <list>)";
    }
}
