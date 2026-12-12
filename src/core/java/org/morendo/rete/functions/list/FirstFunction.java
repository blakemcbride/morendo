/** */
package org.morendo.rete.functions.list;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * @author Dave Woodman 9 May 2021
 *     <p>Implements CLIPS multislot function first$
 *     <p>Returns first value from a multifield
 */
public class FirstFunction implements Function {

    public static final String FIRST = "first$";

    public FirstFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length != 1) {
            throw new IllegalArgumentException(getName() + ": expected one argument");
        }
        // a list of the first element, empty for an empty list, as in CLIPS (it was the element)
        Object[] list = Lists.list(engine, params[0], getName());
        Object[] first = list.length > 0 ? new Object[] {list[0]} : new Object[0];
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.ARRAY, first));
        return ret;
    }

    public String getName() {
        return FIRST;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public ValueType getReturnType() {
        return ValueType.INTEGER_OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(first$ <list>)";
    }
}
