package org.morendo.rete.functions.bit;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

public class BitAndFunction implements Function {

    /** */
    public static final String BIT_AND = "bit-and";

    public BitAndFunction() {}

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        // every argument read through the engine (variables after the first, and nested calls,
        // used to be skipped or read from the first argument)
        if (params == null || params.length == 0) {
            throw new IllegalArgumentException(getName() + ": expected integers");
        }
        long value = Bits.of(engine, params[0], getName());
        for (int i = 1; i < params.length; i++) {
            value = value & Bits.of(engine, params[i], getName());
        }
        DefaultReturnVector returnVector = new DefaultReturnVector();
        returnVector.addReturnValue(new DefaultReturnValue(ValueType.LONG_OBJECT, value));
        return returnVector;
    }

    public String getName() {
        return BIT_AND;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class, ValueParam.class};
    }

    public ValueType getReturnType() {
        return ValueType.LONG_OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(" + BIT_AND + " <int>*)";
    }
}
