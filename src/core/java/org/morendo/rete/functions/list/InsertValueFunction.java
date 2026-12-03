package org.morendo.rete.functions.list;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Peter Lin
 */
public class InsertValueFunction implements Function {

    /** */
    public static final String INSERT_VALUE = "insert$";

    public InsertValueFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length < 3) {
            throw new IllegalArgumentException(
                    getName() + ": expected a list, an index and values");
        }
        Object[] list = Lists.list(engine, params[0]);
        int index = Lists.index(engine, params[1]);
        // 1 to one past the end, as in CLIPS (0 threw IndexOutOfBoundsException and an index
        // past the end appended)
        if (index < 1 || index > list.length + 1) {
            throw new IllegalArgumentException(
                    getName() + ": index " + index + " is not between 1 and " + (list.length + 1));
        }
        List<Object> out = new ArrayList<>(java.util.Arrays.asList(list));
        // nil is a value like another (it threw NullPointerException)
        out.addAll(index - 1, Lists.values(engine, params, 2));
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.ARRAY, out.toArray()));
        return ret;
    }

    public String getName() {
        return INSERT_VALUE;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public ValueType getReturnType() {
        return ValueType.ARRAY;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(insert$ <list> <begin-index> <sing-or-list>)+";
    }
}
