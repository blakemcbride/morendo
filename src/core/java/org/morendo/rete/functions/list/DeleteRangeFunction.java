package org.morendo.rete.functions.list;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * @author Peter Lin
 */
public class DeleteRangeFunction implements Function {

    /** */
    public static final String DELETE_RANGE = "delete$";

    public DeleteRangeFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length != 3) {
            throw new IllegalArgumentException(getName() + ": expected 3 arguments");
        }
        // (delete$ <list> <begin> <end>): 1-based, both ends inclusive; the indexes may be
        // computed (they used to be read only from literals and variables)
        Object[] list = Lists.list(engine, params[0], getName());
        int begin = Lists.index(engine, params[1]);
        int end = Lists.index(engine, params[2]);
        if (begin < 1 || end < begin || end > list.length) {
            throw new IllegalArgumentException(
                    "delete$: no range " + begin + " to " + end + " in a list of " + list.length);
        }
        java.util.List<Object> rlist = new java.util.ArrayList<>();
        for (int idx = 0; idx < list.length; idx++) {
            if (idx < begin - 1 || idx > end - 1) {
                rlist.add(list[idx]);
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.ARRAY, rlist.toArray()));
        return ret;
    }

    public String getName() {
        return DELETE_RANGE;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public ValueType getReturnType() {
        return ValueType.ARRAY;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(delete$ <list> <begin-index> <end-index>)";
    }
}
