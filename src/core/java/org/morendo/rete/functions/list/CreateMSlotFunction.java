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
 * Function for creating a multislot with 1 or more literals
 *
 * @author Peter Lin
 */
public class CreateMSlotFunction implements Function {

    /** */
    public static final String CREATE_MULTISLOT = "create$";

    public CreateMSlotFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        DefaultReturnVector ret = new DefaultReturnVector();
        List<Object> list = new ArrayList<>();
        boolean allText = true;
        if (params != null) {
            for (Parameter param : params) {
                // each argument is evaluated once; a list argument is spliced in (CLIPS lists
                // do not nest)
                Object val =
                        param instanceof ValueParam
                                ? param.getValue()
                                : param.getValue(engine, ValueType.OBJECT);
                if (val instanceof Object[] items) {
                    for (Object item : items) {
                        list.add(item);
                        allText &= item instanceof String;
                    }
                } else {
                    list.add(val);
                    allText &= val instanceof String;
                }
            }
        }
        // a list of texts stays a String[], which the text functions expect; any other mix is
        // an Object[]
        Object[] value = allText && !list.isEmpty() ? list.toArray(new String[0]) : list.toArray();
        ret.addReturnValue(new DefaultReturnValue(ValueType.ARRAY, value));
        return ret;
    }

    public String getName() {
        return CREATE_MULTISLOT;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public ValueType getReturnType() {
        return ValueType.ARRAY;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(create$ <value>+)";
    }
}
