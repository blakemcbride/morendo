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
package org.morendo.rete.functions;

import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;

import java.util.List;

/**
 * DeffunctionFunction is used for functions that are declared in the shell. It is different than a
 * function written in java. Deffunction run interpreted and are mapped to existing functions.
 *
 * @author Peter Lin
 */
public class DeffunctionFunction implements Function {

    /** */
    protected String name = null;

    protected String ppString = null;
    protected Parameter[] parameters = null;
    protected List<?> functions = null;
    protected Class<?>[] functionParams = null;
    protected ValueType returnType;

    /** */
    public DeffunctionFunction() {}

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        DefaultReturnVector ret = new DefaultReturnVector();
        Boolean add = Boolean.FALSE;
        Function existing = engine.findFunction(this.name);
        if (existing != null && !(existing instanceof InterpretedFunction)) {
            engine.writeMessage(
                    "Cannot redefine the built-in function " + this.name + Constants.LINEBREAK,
                    Constants.DEFAULT_OUTPUT);
        } else if (problem() != null) {
            // refused when it is defined, as in CLIPS, not when the line runs
            engine.writeMessage(
                    "The function "
                            + this.name
                            + " was not defined: "
                            + problem()
                            + Constants.LINEBREAK,
                    Constants.DEFAULT_OUTPUT);
        } else {
            // a new definition replaces an earlier deffunction of the same name
            // first we get the actual function from the shell function
            Function[] functions = new Function[this.functions.size()];
            Parameter[][] parameters = new Parameter[this.functions.size()][];
            String[] names = new String[this.functions.size()];
            for (int i = 0; i < functions.length; ++i) {
                ShellFunction sf = (ShellFunction) this.functions.get(i);
                functions[i] = engine.findFunction(sf.getName());
                parameters[i] = sf.getParameters();
                names[i] = sf.getName();
            }
            InterpretedFunction intrfunc =
                    new InterpretedFunction(this.name, this.parameters, functions, parameters);
            intrfunc.setFunctionNames(names);
            intrfunc.configureFunction(engine);
            engine.declareFunction(intrfunc);
            add = Boolean.TRUE;
        }

        DefaultReturnValue rv = new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, add);
        ret.addReturnValue(rv);
        return ret;
    }

    /**
     * What CLIPS refuses a deffunction for, or null: a parameter named twice, a parameter after a
     * wildcard one, a break outside a loop, a variable that nothing gives a value, a loop variable
     * given another value.
     */
    private String problem() {
        java.util.Set<String> names = new java.util.HashSet<>();
        if (this.parameters != null) {
            for (int idx = 0; idx < this.parameters.length; idx++) {
                if (this.parameters[idx] instanceof org.morendo.rete.BoundParam param) {
                    if (!names.add(param.getVariableName())) {
                        return "the parameter ?" + param.getVariableName() + " is named twice";
                    }
                    if (param.isMultislot() && idx < this.parameters.length - 1) {
                        return "no parameter may follow the wildcard parameter $?"
                                + param.getVariableName();
                    }
                }
            }
        }
        if (org.morendo.rete.functions.control.BreakCheck.hasStrayBreak(this.functions)) {
            return org.morendo.rete.functions.control.BreakCheck.MESSAGE;
        }
        return org.morendo.rete.functions.control.VariableCheck.check(
                this.functions, names::contains);
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getName() {
        return this.name;
    }

    public Class<?>[] getParameter() {
        return this.functionParams;
    }

    public ValueType getReturnType() {
        return this.returnType;
    }

    public void setPPString(String text) {
        this.ppString = text;
    }

    public String toPPString(Parameter[] params, int indents) {
        return this.ppString;
    }

    public List<?> getFunction() {
        return functions;
    }

    public void setFunction(List<?> functions) {
        this.functions = functions;
    }

    public Parameter[] getParameters() {
        return parameters;
    }

    public void setParameters(Parameter[] parameters) {
        this.parameters = parameters;
    }
}
