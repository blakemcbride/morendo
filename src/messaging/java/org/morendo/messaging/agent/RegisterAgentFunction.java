/*
 * Copyright 2002-2010 Jamocha
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://ruleml-dev.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.messaging.agent;

import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;

public class RegisterAgentFunction implements Function {

    /** */
    public static final String REGISTER_AGENT = "register-agent";

    public RegisterAgentFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        AgentRegistry.registerAgent(entry(getName(), params));
        DefaultReturnVector ret = new DefaultReturnVector();
        return ret;
    }

    /** The agent the arguments describe; without a time, it is the present one. */
    static AgentEntry entry(String function, Parameter[] params) {
        if (params == null || params.length < 5 || params.length > 6) {
            throw new IllegalArgumentException(
                    function
                            + ": expected <ipaddress> <hostname> <application> <agent app name>"
                            + " <agent app version> [<timestamp>]");
        }
        AgentEntry entry = new AgentEntry();
        entry.setIPAddress(params[0].getStringValue());
        entry.setHostname(params[1].getStringValue());
        entry.setApplication(params[2].getStringValue());
        entry.setAgentApplicationName(params[3].getStringValue());
        entry.setAgentApplicationVersion(params[4].getStringValue());
        entry.setTimestamp(
                params.length == 6 ? params[5].getLongValue() : System.currentTimeMillis());
        return entry;
    }

    public String getName() {
        return REGISTER_AGENT;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {String[].class};
    }

    public ValueType getReturnType() {
        return ValueType.RETURN_VOID;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(register-agent <ipaddress> <hostname> <application> <agent app name> <agent app"
                + " version> [<timestamp>])";
    }
}
