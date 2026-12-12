package org.morendo.rete.functions.analysis;

import org.morendo.rete.BaseSlot;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.Template;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

import java.math.BigDecimal;

public class SetDistinctCount implements Function {

    /** */
    public static final String SET_DISTINCT_COUNT = "set-distinct-count";

    public SetDistinctCount() {}

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        Boolean success = Boolean.FALSE;
        if (params != null && params.length == 3) {
            String template = params[0].getStringValue();
            String slotname = params[1].getStringValue();
            BigDecimal count = params[2].getBigDecimalValue();
            Template deftemplate = engine.findTemplate(template);
            BaseSlot sl = deftemplate == null ? null : deftemplate.getSlot(slotname);
            if (sl == null) {
                throw new IllegalArgumentException(
                        getName() + ": no slot " + slotname + " in a template " + template);
            }
            if (count == null || count.signum() < 0) {
                throw new IllegalArgumentException(
                        getName() + ": expected a count of 0 or more, got " + count);
            }
            sl.setDistinctCount(count.longValue());
            success = Boolean.TRUE;
        }
        DefaultReturnVector returnVector = new DefaultReturnVector();
        DefaultReturnValue returnVal = new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, success);
        returnVector.addReturnValue(returnVal);
        return returnVector;
    }

    public String getName() {
        return SET_DISTINCT_COUNT;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class, ValueParam.class, ValueParam.class};
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(set-distinct-count <template> <slot> <distinct-count>)";
    }
}
