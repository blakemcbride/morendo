package org.morendo.rete.functions.list;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

public class MemberTestFunction implements Function {

    /** */
    public static final String MEMBER_TEST = "member$";

    public MemberTestFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length != 2) {
            throw new IllegalArgumentException(getName() + ": expected 2 arguments");
        }
        // the 1-based position of the first match, or FALSE, as in CLIPS (it was TRUE); the item
        // is read through the engine
        Object item = params[0].getValue(engine, ValueType.OBJECT);
        Object[] list = Lists.list(engine, params[1]);
        Object result = Boolean.FALSE;
        for (int idx = 0; idx < list.length; idx++) {
            // as eq compares: the string "a" is not the symbol a (it was found)
            if (org.morendo.rete.Evaluate.evaluateEq(list[idx], item)) {
                result = Integer.valueOf(idx + 1);
                break;
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(
                new DefaultReturnValue(
                        result instanceof Boolean
                                ? ValueType.BOOLEAN_OBJECT
                                : ValueType.INTEGER_OBJECT,
                        result));
        return ret;
    }

    public String getName() {
        return MEMBER_TEST;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public ValueType getReturnType() {
        return ValueType.OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(member$ <single> <list>)";
    }
}
