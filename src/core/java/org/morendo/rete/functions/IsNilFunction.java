package org.morendo.rete.functions;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * @author Dave Woodman
 *     <p>Returns true if all of the parameters equate to CLIPS nil
 */
public class IsNilFunction implements Function {

    public static final String ISNIL = "is-nil";

    public IsNilFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        // TRUE when every argument is nil, any argument read through the engine (each was cast
        // to a variable: (is-nil nil) threw ClassCastException), as is-not-nil does
        if (params == null || params.length == 0) {
            throw new IllegalArgumentException(getName() + ": expected arguments");
        }
        Boolean eq = Boolean.TRUE;
        for (Parameter param : params) {
            if (!org.morendo.rete.Symbol.isNil(param.getValue(engine, ValueType.OBJECT))) {
                eq = Boolean.FALSE;
                break;
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, eq));
        return ret;
    }

    public String getName() {
        return ISNIL;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(is-nil <binding>)+\n"
                + "Function description:\n"
                + "\tCompares the bindings against 'nil'\n"
                + "\tReturns true if all bindings are nil, false if one or more are not"
                + " or in the event of a variable not being bound.";
    }
}
