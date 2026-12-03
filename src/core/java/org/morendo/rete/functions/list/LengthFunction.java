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
 * Function for creating a multislot with 1 or more literals
 *
 * @author Peter Lin
 */
public class LengthFunction implements Function {

    /** */
    public static final String LENGTH = "length$";

    public LengthFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length != 1) {
            throw new IllegalArgumentException(getName() + ": expected one argument");
        }
        // the number of elements of a list; the number of characters of a string or symbol, as
        // in CLIPS (it used to be 0)
        Object val = params[0].getValue(engine, ValueType.OBJECT);
        int size;
        if (val instanceof Object[] ary) {
            size = ary.length;
        } else if (val instanceof java.util.List<?> list) {
            size = list.size();
        } else if (val == null || Constants.NIL_SYMBOL.equals(val)) {
            size = 0;
        } else {
            size = val.toString().length();
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.INTEGER_OBJECT, Integer.valueOf(size)));
        return ret;
    }

    public String getName() {
        return LENGTH;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public ValueType getReturnType() {
        return ValueType.INTEGER_OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(length$ <list>)";
    }
}
