package org.morendo.rete.functions;

import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

public class IsNotNilFunction implements Function {

    public static final String ISNOTNIL = "is-not-nil";

    public IsNotNilFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        // TRUE when every argument has a value other than nil; a variable is read through the
        // engine, so a shell variable counts (it used to give FALSE)
        Boolean eq = Boolean.TRUE;
        if (params == null || params.length == 0) {
            eq = Boolean.FALSE;
        } else {
            for (Parameter param : params) {
                Object val = param.getValue(engine, ValueType.OBJECT);
                if (val == null || Constants.NIL_SYMBOL.equals(val)) {
                    eq = Boolean.FALSE;
                    break;
                }
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, eq));
        return ret;
    }

    public String getName() {
        return ISNOTNIL;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(is-not-nil <binding>)+\n"
                + "Function description:\n"
                + "\tCompares the bindings against 'nil'\n"
                + "\treturns true if all bindings are not nil, false if one or more are nil"
                + " or in the event of a variable not being bound.";
    }
}
