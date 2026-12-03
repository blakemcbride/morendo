package org.morendo.rete.functions.list;

import org.morendo.rete.BoundParam;
import org.morendo.rete.ConversionUtils;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * Function for creating a string from a multifield. This extends the CLIPS function of the same
 * name by taking multiple multifields as parameters as opposed to a single string.
 *
 * @author Dave Woodman
 */
public class ImplodeFunction implements Function {

    /** Creates a String from a multifield */
    public static final String IMPLODE = "implode$";

    public ImplodeFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        DefaultReturnVector ret = new DefaultReturnVector();
        StringBuilder text = new StringBuilder();
        for (int idx = 0; idx < params.length; idx++) {
            if (params[idx] instanceof BoundParam bp) {
                bp.resolveBinding(engine);
            }
            Object list =
                    params[idx] instanceof ValueParam
                            ? params[idx].getValue()
                            : params[idx].getValue(engine, ValueType.ARRAY);
            Object[] fields = list instanceof Object[] items ? items : new Object[] {list};
            for (Object field : fields) {
                if (text.length() > 0) {
                    text.append(' ');
                }
                // as CLIPS: a string in quotes, a symbol as it is (both used to print bare)
                text.append(ConversionUtils.formatSlot(field));
            }
        }
        ret.addReturnValue(new DefaultReturnValue(ValueType.STRING, text.toString()));
        return ret;
    }

    public String getName() {
        return IMPLODE;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public ValueType getReturnType() {
        return ValueType.STRING;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(implode$ <multifield>+)";
    }
}
