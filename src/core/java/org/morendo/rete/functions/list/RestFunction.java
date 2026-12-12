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
 * @author Dave Woodman - 9th May 2021
 *     <p>Implements CLIPS rest$ function
 *     <p>Returns all but fist value from a multifield value
 */
public class RestFunction implements Function {

    public static final String REST = "rest$";

    public RestFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length != 1) {
            throw new IllegalArgumentException(getName() + ": expected one argument");
        }
        Object[] list = Lists.list(engine, params[0], getName());
        Object[] rest =
                list.length > 1
                        ? java.util.Arrays.copyOfRange(list, 1, list.length)
                        : new Object[0];
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.ARRAY, rest));
        return ret;
    }

    public ValueType getReturnType() {
        return ValueType.ARRAY;
    }

    public String getName() {
        return REST;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(rest$ <list>)";
    }
}
