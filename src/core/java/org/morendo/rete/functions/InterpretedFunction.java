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

import org.morendo.rete.BoundParam;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.FunctionParam2;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.Scope;
import org.morendo.rete.ValueType;

import java.util.HashMap;
import java.util.Map;

/**
 * @author Peter Lin
 */
public class InterpretedFunction implements Function, Scope {

    /** */
    private String name = null;

    protected String ppString = null;
    protected Parameter[] inputParams = null;
    private Function[] internalFunction = null;

    /**
     * these are the functions we pass to the top level function. they may be different than the
     * input parameters for the function.
     */
    private Parameter[][] functionParams = null;

    /**
     * The names of the body's calls, looked up on every call so that a call to this function
     * itself, or to a deffunction defined (or redefined) later, reaches the current definition.
     */
    private String[] functionNames = null;

    private HashMap<String, Object> bindings = new HashMap<>();

    /** The values the running call gave the parameters that its body has bound anew. */
    private Map<String, Object> arguments = Map.of();

    /** */
    public InterpretedFunction(
            String name, Parameter[] params, Function[] func, Parameter[][] functionParams) {
        this.name = name;
        this.inputParams = params;
        this.internalFunction = func;
        this.functionParams = functionParams;
    }

    public void configureFunction(Rete engine) {}

    public void setFunctionNames(String[] names) {
        this.functionNames = names;
    }

    private Function bodyFunction(Rete engine, int idx) {
        Function f = this.internalFunction[idx];
        if (this.functionNames != null) {
            Function current = engine.findFunction(this.functionNames[idx]);
            if (current != null) {
                f = current;
            }
        }
        if (f == null) {
            throw new IllegalArgumentException(
                    "unknown function: "
                            + (this.functionNames != null ? this.functionNames[idx] : "?"));
        }
        return f;
    }

    /* (non-Javadoc)
     * @see org.morendo.rete.Function#executeFunction(org.morendo.rete.Rete, org.morendo.rete.Parameter[])
     */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        // the first thing we do is set the values
        DefaultReturnVector ret = new DefaultReturnVector();
        int fixed = this.inputParams.length;
        boolean wildcard =
                fixed > 0
                        && this.inputParams[fixed - 1] instanceof BoundParam last
                        && last.isMultislot();
        if (wildcard) {
            fixed--;
        }
        if (params.length == fixed || (wildcard && params.length > fixed)) {
            // every call gets its own variables: a recursive call must not overwrite the
            // parameters and locals of the calls still running
            HashMap<String, Object> frame = new HashMap<>();
            for (int idx = 0; idx < fixed; idx++) {
                BoundParam bp = (BoundParam) this.inputParams[idx];
                // the argument's value, evaluated in the caller's scope: a nested call yields
                // its result, a variable its binding, a literal itself
                frame.put(bp.getVariableName(), params[idx].getValue(engine, ValueType.OBJECT));
            }
            if (wildcard) {
                // $?rest takes the remaining arguments as one list; list arguments are spliced
                java.util.List<Object> rest = new java.util.ArrayList<>();
                for (int idx = fixed; idx < params.length; idx++) {
                    Object val = params[idx].getValue(engine, ValueType.OBJECT);
                    if (val instanceof Object[] items) {
                        rest.addAll(java.util.Arrays.asList(items));
                    } else {
                        rest.add(val);
                    }
                }
                frame.put(((BoundParam) this.inputParams[fixed]).getVariableName(), rest.toArray());
            }
            HashMap<String, Object> callerFrame = this.bindings;
            Map<String, Object> callerArguments = this.arguments;
            this.bindings = frame;
            this.arguments = Map.of();
            engine.pushScope(this);
            try {
                for (int idx = 0; idx < functionParams.length; idx++) {
                    prepare(engine, this.functionParams[idx]);
                    ret =
                            (DefaultReturnVector)
                                    bodyFunction(engine, idx)
                                            .executeFunction(engine, this.functionParams[idx]);
                }
            } catch (org.morendo.rete.functions.control.ControlFlow flow) {
                if (!flow.isReturn()) {
                    // a break no loop of this function caught: an error, as CLIPS has it (the
                    // function ended there and answered nothing)
                    throw new IllegalStateException(
                            "break: not inside a loop, in the function " + getName());
                }
                // (return <value>) leaves the body with the value
                ret = new DefaultReturnVector();
                ret.addReturnValue(new DefaultReturnValue(ValueType.OBJECT, flow.getValue()));
            } finally {
                engine.popScope();
                this.bindings = callerFrame;
                this.arguments = callerArguments;
            }
            return ret;
        } else {
            // a wrong argument count is an error, as in CLIPS (it used to answer FALSE)
            throw new IllegalArgumentException(
                    "Function "
                            + this.name
                            + " expected "
                            + (wildcard ? "at least " : "exactly ")
                            + fixed
                            + " argument(s), got "
                            + params.length);
        }
    }

    /** Resolves the variables of a body statement against this function's scope. */
    private static void prepare(Rete engine, Parameter[] params) {
        if (params == null) {
            return;
        }
        for (Parameter param : params) {
            if (param instanceof BoundParam bp) {
                bp.resolveBinding(engine);
            } else if (param instanceof FunctionParam2 call) {
                call.setEngine(engine);
            }
        }
    }

    public String getName() {
        return this.name;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {BoundParam.class};
    }

    public ValueType getReturnType() {
        return ValueType.OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return ppString;
    }

    public Parameter[] getInputParameters() {
        return inputParams;
    }

    public Parameter[][] getFunctionParams() {
        return functionParams;
    }

    public void setFunctionParams(Parameter[][] functionParams) {
        this.functionParams = functionParams;
    }

    public Object getBindingValue(Object var) {
        return this.bindings.get(var);
    }

    public void setBindingValue(String name, Object value) {
        if (isParameter(name) && !this.arguments.containsKey(name)) {
            if (this.arguments.isEmpty()) {
                this.arguments = new HashMap<>();
            }
            this.arguments.put(name, this.bindings.get(name));
        }
        this.bindings.put(name, value);
    }

    private boolean isParameter(String name) {
        for (Parameter param : this.inputParams) {
            if (param instanceof BoundParam bp && name.equals(bp.getVariableName())) {
                return true;
            }
        }
        return false;
    }

    /** A parameter has the value the call gave it again, another variable none. */
    public void unbind(String name) {
        if (this.arguments.containsKey(name)) {
            this.bindings.put(name, this.arguments.get(name));
        } else if (!isParameter(name)) {
            this.bindings.remove(name);
        }
    }

    public boolean isBound(String name) {
        return this.bindings.containsKey(name);
    }
}
