/*
 * Copyright 2006 Nikolaus Koemm, Christian Ebert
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
package org.morendo.rete.functions;

import org.morendo.rete.BoundParam;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.FunctionParam2;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * @author Nikolaus Koemm, Christian Ebert
 *     <p>Returns the absolute value of a double value.
 */
public class IfFunction implements Function {

    /** */
    public static final String IF = "if";

    /** */
    public IfFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.OBJECT;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        Object result = null;
        // as in CLIPS, FALSE when no branch runs ((if FALSE then 1) answered Java null, which a
        // slot could not hold)
        boolean ran = false;
        if (params != null) {
            if (params.length >= 3) {
                // CLIPS truth: anything but FALSE is true
                boolean conditionValue = Truth.isTrue(engine, params[0]);
                if (params[1] instanceof ValueParam && "then".equals(params[1].getStringValue())) {
                    boolean elseExpressions = false;
                    for (int i = 2; i < params.length; ++i) {
                        if (params[i] instanceof ValueParam
                                && "else".equals(params[i].getStringValue())) {
                            elseExpressions = true;
                        } else {
                            if ((conditionValue && !elseExpressions)
                                    || (!conditionValue && elseExpressions)) {
                                ran = true;
                                if (params[i] instanceof ValueParam) {
                                    ValueParam n = (ValueParam) params[i];
                                    result = n.getValue();
                                } else if (params[i] instanceof BoundParam) {
                                    BoundParam bp = (BoundParam) params[i];
                                    result = engine.getBinding(bp.getVariableName());
                                } else if (params[i] instanceof FunctionParam2) {
                                    FunctionParam2 n = (FunctionParam2) params[i];
                                    n.setEngine(engine);
                                    n.lookUpFunction();
                                    ReturnVector rval = (ReturnVector) n.getValue();
                                    if (rval.size() > 0) {
                                        result = rval.firstReturnValue().getValue();
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!ran) {
            result = Boolean.FALSE;
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        DefaultReturnValue rv = new DefaultReturnValue(ValueType.OBJECT, result);
        ret.addReturnValue(rv);
        return ret;
    }

    public String getName() {
        return IF;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length >= 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(if");
            int idx = 0;
            if (params[idx] instanceof BoundParam) {
                BoundParam bp = (BoundParam) params[idx];
                buf.append(" ?" + bp.getVariableName());
            } else if (params[idx] instanceof ValueParam) {
                buf.append(" " + params[idx].getStringValue());
            } else {
                buf.append(" " + params[idx].getStringValue());
            }
            buf.append(")");
            return buf.toString();
        } else {
            return "(if <boolean expression> then <expression>+ [else <expression>+])\n"
                    + "Function description:\n"
                    + "\tExecutes the expressions after then if the boolean expressions"
                    + " evaluates to true, otherwise it executes the expressions after the"
                    + " optional else.";
        }
    }
}
