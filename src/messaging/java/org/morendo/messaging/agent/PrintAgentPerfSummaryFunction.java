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

import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;

import java.util.List;

public class PrintAgentPerfSummaryFunction implements Function {

    /** */
    public static final String PRINT_AGENT_PERF = "pprint-agent-perf-summary";

    public PrintAgentPerfSummaryFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        for (List<AgentPerformanceSummary> summaries : AgentRegistry.getPerformanceSummaries()) {
            StringBuilder text = new StringBuilder();
            for (AgentPerformanceSummary sum : summaries) {
                if (text.isEmpty()) {
                    text.append("IP Address: ").append(sum.getIPAddress());
                    text.append(" Hostname: ").append(sum.getHostname());
                    text.append(" Application: ").append(sum.getApplication());
                    text.append(Constants.LINEBREAK);
                }
                text.append("    Ave Response: ").append(sum.getAverageResponseTime());
                text.append("    Ave Fired: ").append(sum.getAverageRulesFired());
                text.append("    Total Requests: ").append(sum.getRequests());
                text.append("    Total Rules Fired: ").append(sum.getTotalRulesFired());
                text.append(Constants.LINEBREAK);
            }
            engine.writeMessage(text.toString(), Constants.DEFAULT_OUTPUT);
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        return ret;
    }

    public String getName() {
        return PRINT_AGENT_PERF;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[0];
    }

    public ValueType getReturnType() {
        return ValueType.RETURN_VOID;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(" + PRINT_AGENT_PERF + ")";
    }
}
