package org.morendo.rete.functions.list;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

public class SubsetpFunction implements Function {

    /** Checks if one multifield is a subset of the other */
    public static final String SUBSETP = "subsetp";

    public SubsetpFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length != 2) {
            throw new IllegalArgumentException(getName() + ": expected 2 arguments");
        }
        // both lists through the engine (a variable as the second argument cast the first to a
        // variable: ClassCastException), compared as eq compares
        Object[] subset = Lists.list(engine, params[0], getName());
        Object[] set = Lists.list(engine, params[1], getName());
        Boolean result = Boolean.TRUE;
        for (Object check : subset) {
            boolean found = false;
            for (Object element : set) {
                if (org.morendo.rete.Evaluate.evaluateEq(check, element)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                result = Boolean.FALSE;
                break;
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, result));
        return ret;
    }

    public String getName() {
        return SUBSETP;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(subsetp <multifield> <multifield>)\n"
                + " checks that first multifield is a subset of the second";
    }
}
