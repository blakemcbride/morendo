package org.morendo.rete.functions.list;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

import java.util.Arrays;
import java.util.List;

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
        // the 1-based position of the first match, or FALSE, as in CLIPS (it was TRUE). Several
        // fields, a list, are looked for as a sequence: the answer is its first and last position
        Object[] fields = Lists.list(engine, params[0]);
        List<Object> list = Arrays.asList(Lists.list(engine, params[1], getName()));
        DefaultReturnValue result = new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, Boolean.FALSE);
        for (int idx = 0; idx < list.size(); idx++) {
            if (Lists.startsAt(list, idx, fields)) {
                int last = idx + fields.length;
                result =
                        fields.length == 1
                                ? new DefaultReturnValue(ValueType.INTEGER_OBJECT, last)
                                : new DefaultReturnValue(
                                        ValueType.ARRAY, new Object[] {idx + 1, last});
                break;
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(result);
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
        return "(member$ <value or list> <list>)";
    }
}
