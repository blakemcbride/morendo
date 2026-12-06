/*
 * Copyright 2002-2007 Peter Lin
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
package org.morendo.rete.functions.analysis;

import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Deffact;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rete.WorkingMemory;
import org.morendo.rete.exception.AssertException;
import org.morendo.rule.Rule;
import org.morendo.rule.util.GenerateFacts;

import java.util.List;

/**
 * @author Peter Lin
 *     <p>ClearFunction will call Rete.clear()
 */
public class TestRuleFunction implements Function {

    /** */
    public static final String TESTRULE = "test-rule";

    public TestRuleFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    /** TRUE when there are facts for the rule; what they do is printed, as by (watch all). */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        boolean found = false;
        if (params != null && params.length == 1) {
            Rule r = GenerateFactsFunction.rule(engine, params[0], TESTRULE);
            List<Object> facts = GenerateFacts.findFacts(r, engine);
            found = facts != null;
            if (found) {
                test(engine, facts);
            } else {
                engine.writeMessage(
                        TESTRULE
                                + ": found no facts for rule "
                                + r.getName()
                                + Constants.LINEBREAK);
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, found));
        return ret;
    }

    private static void test(Rete engine, List<Object> facts) {
        WorkingMemory memory = engine.getWorkingMemory();
        boolean activations = memory.getAgenda().watch();
        boolean watchFacts = memory.watchFact();
        boolean rules = memory.watchRules();
        engine.setWatch(Rete.Watch.ALL);
        try {
            for (Object data : facts) {
                if (data instanceof Deffact deffact) {
                    engine.assertFact(deffact);
                } else {
                    engine.assertObject(data, null, false, true);
                }
            }
            engine.fire();
        } catch (AssertException e) {
            throw new IllegalArgumentException(TESTRULE + ": " + e, e);
        } finally {
            // what was watched before, also after an error (everything, or nothing)
            memory.getAgenda().setWatch(activations);
            memory.setWatchFact(watchFacts);
            memory.setWatchRules(rules);
        }
    }

    public String getName() {
        return TESTRULE;
    }

    /** The function does not take any parameters */
    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        if (indents > 0) {
            StringBuilder buf = new StringBuilder();
            for (int idx = 0; idx < indents; idx++) {
                buf.append(" ");
            }
            buf.append("(test-rule)");
            return buf.toString();
        } else {
            return "(test-rule [rule])\n"
                    + "Function description:\n"
                    + "\tGenerate the facts for a rule, assert them and\n"
                    + "\tcall (fire).\n";
        }
    }
}
