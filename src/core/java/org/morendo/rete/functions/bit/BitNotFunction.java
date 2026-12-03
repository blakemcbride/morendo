package org.morendo.rete.functions.bit;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

public class BitNotFunction implements Function {

    /** */
    public static final String BIT_NOT = "bit-not";

    public BitNotFunction() {}

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length != 1) {
            throw new IllegalArgumentException(getName() + ": expected one integer");
        }
        long value = ~Bits.of(engine, params[0], getName());
        DefaultReturnVector returnVector = new DefaultReturnVector();
        returnVector.addReturnValue(new DefaultReturnValue(ValueType.LONG_OBJECT, value));
        return returnVector;
    }

    public String getName() {
        return BIT_NOT;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class, ValueParam.class};
    }

    public ValueType getReturnType() {
        return ValueType.LONG_OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return null;
    }
}
