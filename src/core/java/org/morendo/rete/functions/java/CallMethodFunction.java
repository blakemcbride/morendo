/*
 * Copyright 2002-2010 Peter Lin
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
package org.morendo.rete.functions.java;

import org.morendo.rete.BoundParam;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Defclass;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;

/**
 * Call method for invoking arbitrary java methods. The function uses defclass to find the method,
 * since that is the entry point for java classes.
 *
 * @author Peter Lin
 */
public class CallMethodFunction implements Function {

    /** */
    public static final String CALL_MEMBER = "call";

    /** */
    public CallMethodFunction() {
        super();
    }

    /**
     * By default, the function returns Object type. Since the function can be used to call any
     * number of getXXX methods and we wrap all primitives in their object equivalent, returning
     * Object type makes the most sense.
     */
    public ValueType getReturnType() {
        return ValueType.OBJECT;
    }

    /** */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        Object rtn = null;
        DefaultReturnVector drv = new DefaultReturnVector();
        DefaultReturnValue rvalue = null;
        if (engine != null && params != null && params.length >= 2) {
            BoundParam bp = (BoundParam) params[0];
            ValueParam slot = (ValueParam) params[1];
            ArrayList<Object> callparam = new ArrayList<>();
            if (params.length > 2) {
                for (int idx = 2; idx < params.length; idx++) {
                    if (params[idx] instanceof BoundParam) {
                        BoundParam bp2 = (BoundParam) params[idx];
                        Object resolvedValue = null;
                        if (bp2.isObjectBinding()) {
                            resolvedValue = bp2.getValue(engine, ValueType.OBJECT);
                        } else {
                            resolvedValue = engine.getBinding(bp2.getVariableName());
                        }
                        // Java gets a symbol as its name
                        resolvedValue = org.morendo.rete.Symbol.toJava(resolvedValue);
                        if (resolvedValue.getClass().isArray()) {
                            Object[] arr = (Object[]) resolvedValue;
                            callparam.add(arr);
                        } else {
                            callparam.add(resolvedValue);
                        }
                    } else if (params[idx] instanceof ValueParam) {
                        callparam.add(org.morendo.rete.Symbol.toJava(params[idx].getValue()));
                    }
                }
            }
            Object instance = bp.getValue(engine, ValueType.OBJECT);
            Defclass dc = engine.findDefclass(instance);
            // we check to make sure the Defclass exists
            if (dc != null) {
                Method callm = dc.getCallMethod(slot.getStringValue(), callparam.toArray());
                if (callm != null) {
                    try {
                        rtn = callm.invoke(instance, callparam.toArray());
                        ValueType rtype = getMethodReturnType(callm);
                        rvalue = new DefaultReturnValue(rtype, rtn);
                    } catch (IllegalAccessException e) {
                        rvalue =
                                new DefaultReturnValue(
                                        ValueType.STRING,
                                        "IllegalAccessException: could not invoke the method due to"
                                                + " access privledge");
                    } catch (InvocationTargetException e) {
                        rvalue =
                                new DefaultReturnValue(
                                        ValueType.STRING,
                                        "InvocationTargetException: could not invoke the method");
                    }
                } else
                    rvalue =
                            new DefaultReturnValue(
                                    ValueType.STRING, "Unknown method " + slot.getStringValue());
            } else
                rvalue =
                        new DefaultReturnValue(
                                ValueType.STRING,
                                "Variable " + bp.getVariableName() + " has no associated defclass");
        } else {
            // it used to answer no value at all, which ended the shell
            throw new IllegalArgumentException("call: expects an object and a method name");
        }
        drv.addReturnValue(rvalue);
        return drv;
    }

    public String getName() {
        return CALL_MEMBER;
    }

    /**
     * The current implementation expects 3 parameters in the following sequence:<br>
     * BoundParam - the bound object StringParam - the slot name ValueParam - the value to set the
     * field <br>
     * Example: (set-member ?objectVariable slotName value)
     */
    public Class<?>[] getParameter() {
        return new Class<?>[] {BoundParam.class, ValueParam.class, ValueParam[].class};
    }

    /**
     * For now, this utility method is here, but maybe I should move it to some place else later.
     *
     * @param m
     * @return
     */
    public ValueType getMethodReturnType(Method m) {
        if (m.getReturnType() == String.class) {
            return ValueType.STRING;
        } else if (m.getReturnType() == int.class || m.getReturnType() == Integer.class) {
            return ValueType.INT_PRIM;
        } else if (m.getReturnType() == short.class || m.getReturnType() == Short.class) {
            return ValueType.SHORT_PRIM;
        } else if (m.getReturnType() == long.class || m.getReturnType() == Long.class) {
            return ValueType.LONG_PRIM;
        } else if (m.getReturnType() == float.class || m.getReturnType() == Float.class) {
            return ValueType.FLOAT_PRIM;
        } else if (m.getReturnType() == double.class || m.getReturnType() == Double.class) {
            return ValueType.DOUBLE_PRIM;
        } else {
            return ValueType.OBJECT;
        }
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            return buf.toString();
        } else {
            return "(call <binding> <methodName> <parameter>)";
        }
    }
}
