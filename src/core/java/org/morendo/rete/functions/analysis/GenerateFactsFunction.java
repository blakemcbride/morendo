/*
 * Copyright 2002-2006 Peter Lin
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
import org.morendo.rete.util.IOUtilities;
import org.morendo.rule.Defrule;
import org.morendo.rule.util.GenerateFacts;

import java.util.ArrayList;

/**
 * @author Peter Lin
 *     <p>Generate facts will call the utility class with the Rule object and return an Object[]
 *     array of facts. Depending on the rule, there should be one or more deffacts or object
 *     instances. The way to use this is to bind the result or add it to a list.
 */
public class GenerateFactsFunction implements Function {

    /** */
    public static final String GENERATEFACTS = "generate-facts";

    public GenerateFactsFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.OBJECT;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        DefaultReturnVector ret = new DefaultReturnVector();
        // printed unless false is given (the shell showed the facts as Deffact@5082d622)
        boolean echo = true;
        ArrayList<?> facts = null;
        String output = null;
        if (params != null && params.length >= 1) {
            Defrule r = (Defrule) engine.findRule(params[0].getStringValue());
            if (params.length >= 2) {
                echo =
                        org.morendo.rete.functions.Truth.isTrue(
                                params[1].getValue(engine, ValueType.OBJECT));
            }
            // if there's 3 parameters, it means we should save the fact
            // to a file
            if (params.length == 3) {
                output = params[2].getStringValue();
            }
            facts = GenerateFacts.generateFacts(r, engine);
            if (facts.size() > 0) {
                if (echo) {
                    for (Object data : facts) {
                        if (data instanceof Deffact f) {
                            engine.writeMessage(f.toPPString().trim() + Constants.LINEBREAK);
                        } else {
                            engine.writeMessage(data + Constants.LINEBREAK);
                        }
                    }
                }
                if (output != null) {
                    // we need to save facts to a file
                    IOUtilities.saveFacts(facts, output);
                }
                if (!echo) {
                    ret.addReturnValue(new DefaultReturnValue(ValueType.OBJECT, facts.toArray()));
                }
            } else {
                DefaultReturnValue rv =
                        new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, Boolean.FALSE);
                ret.addReturnValue(rv);
            }
        }
        return ret;
    }

    public String getName() {
        return GENERATEFACTS;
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
            buf.append("(generate-facts)");
            return buf.toString();
        } else {
            return "(generate-facts [<rule> [true | false] [output])\n"
                    + "Function description:\n"
                    + "\tGenerates the trigger facts for a single rule\n";
        }
    }
}
