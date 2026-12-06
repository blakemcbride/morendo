package org.morendo.messaging.agent;

import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;

public class UnregisterAgentFunction implements Function {

    /** */
    public static final String UNREGISTER_AGENT = "unregister-agent";

    public UnregisterAgentFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        AgentRegistry.removeAgent(RegisterAgentFunction.entry(getName(), params));
        DefaultReturnVector ret = new DefaultReturnVector();
        return ret;
    }

    public String getName() {
        return UNREGISTER_AGENT;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {String[].class};
    }

    public ValueType getReturnType() {
        return ValueType.RETURN_VOID;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(unregister-agent <ipaddress> <hostname> <application> <agent app name> <agent app"
                + " version> [<timestamp>])";
    }
}
