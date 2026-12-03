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

/**
 * @author Peter Lin
 */
public class GetMemberFunction implements Function {

    /** */
    public static final String GET_MEMBER = "get-member";

    /** */
    public GetMemberFunction() {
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

    /* (non-Javadoc)
     * @see woolfel.engine.rete.Function#executeFunction(woolfel.engine.rete.Rete, woolfel.engine.rete.Parameter[])
     */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (engine == null || params == null || params.length != 2) {
            // it used to answer no value at all, which ended the shell
            throw new IllegalArgumentException("get-member: expects an object and a property name");
        }
        Object instance = params[0].getValue(engine, ValueType.OBJECT);
        String property = params[1].getValue(engine, ValueType.STRING).toString();
        Defclass dc = instance == null ? null : engine.findDefclass(instance);
        if (dc == null) {
            throw new IllegalArgumentException(
                    "get-member: "
                            + (instance == null ? "nil" : instance.getClass().getName())
                            + " is not a declared class (defclass)");
        }
        Method getm = dc.getReadMethod(property);
        if (getm == null) {
            throw new IllegalArgumentException(
                    "get-member: "
                            + instance.getClass().getName()
                            + " has no property "
                            + property);
        }
        DefaultReturnVector drv = new DefaultReturnVector();
        DefaultReturnValue rvalue;
        try {
            Object rtn = getm.invoke(instance, new Object[0]);
            ValueType rtype = getMethodReturnType(getm);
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
        drv.addReturnValue(rvalue);
        return drv;
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rete.Function#getName()
     */
    public String getName() {
        return GET_MEMBER;
    }

    /**
     * The current implementation expects 3 parameters in the following sequence:<br>
     * BoundParam - the bound object StringParam - the slot name ValueParam - the value to set the
     * field <br>
     * Example: (set-member ?objectVariable slotName value)
     */
    public Class<?>[] getParameter() {
        return new Class<?>[] {BoundParam.class, ValueParam.class};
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
            return "(get-member <binding> <slot>)";
        }
    }
}
