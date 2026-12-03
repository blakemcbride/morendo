package org.morendo.rete.functions.list;

import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * Nth function will return the value at the given index
 *
 * @author Peter Lin
 */
public class NthFunction implements Function {

    /** */
    public static final String NTH = "nth$";

    public NthFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length != 2) {
            throw new IllegalArgumentException(getName() + ": expected 2 arguments");
        }
        // 1-based; past the end is nil, as in CLIPS (it was FALSE, and 0 threw)
        int index = Lists.index(engine, params[0]);
        if (index < 1) {
            throw new IllegalArgumentException("nth$: the index must be 1 or more, got " + index);
        }
        Object[] list = Lists.list(engine, params[1]);
        Object val = index <= list.length ? list[index - 1] : Constants.NIL_SYMBOL;
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.OBJECT, val));
        return ret;
    }

    public String getName() {
        return NTH;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public ValueType getReturnType() {
        return ValueType.INTEGER_OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(nth$ <single-value> <list>)";
    }
}
