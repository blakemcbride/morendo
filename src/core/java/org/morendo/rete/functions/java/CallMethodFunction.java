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
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rete.util.ReflectionUtil;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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

    /**
     * (call object method arg...): invokes the public method of the object's class whose parameters
     * take the arguments best; numbers are converted to the parameter types, a symbol is passed as
     * its name and nil as null. Any object will do, declared with defclass or not. A method that
     * cannot be found or that throws is an error.
     */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (engine == null || params == null || params.length < 2) {
            // it used to answer no value at all, which ended the shell
            throw new IllegalArgumentException("call: expects an object and a method name");
        }
        Object instance =
                org.morendo.rete.Symbol.toJava(params[0].getValue(engine, ValueType.OBJECT));
        String name = String.valueOf(params[1].getValue(engine, ValueType.STRING));
        if (instance == null || org.morendo.rete.Symbol.isNil(instance)) {
            throw new IllegalArgumentException("call: nil has no method " + name);
        }
        Object[] args = new Object[params.length - 2];
        for (int idx = 2; idx < params.length; idx++) {
            // a variable, a literal or a nested call alike (nested calls were dropped)
            args[idx - 2] = params[idx].getValue(engine, ValueType.OBJECT);
        }
        List<Method> named = new ArrayList<>();
        for (Method m : instance.getClass().getMethods()) {
            if (m.getName().equals(name)) {
                named.add(m);
            }
        }
        Method callm = ReflectionUtil.bestMatch(named, args);
        if (callm == null) {
            throw new IllegalArgumentException(
                    "call: "
                            + instance.getClass().getName()
                            + " has no method "
                            + name
                            + " taking "
                            + Arrays.toString(args));
        }
        callm = ReflectionUtil.accessible(callm, instance.getClass());
        Object rtn;
        try {
            rtn = callm.invoke(instance, ReflectionUtil.convertArgs(callm, args));
        } catch (IllegalAccessException e) {
            throw new IllegalArgumentException("call: " + name + " is not accessible", e);
        } catch (InvocationTargetException e) {
            throw new IllegalArgumentException(
                    "call: " + name + " failed: " + e.getCause(), e.getCause());
        }
        DefaultReturnVector drv = new DefaultReturnVector();
        drv.addReturnValue(new DefaultReturnValue(getMethodReturnType(callm), rtn));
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
            return "(call <object> <methodName> <argument>*)";
        }
    }
}
