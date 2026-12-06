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
import org.morendo.rete.FunctionParam2;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rete.exception.AssertException;

import java.beans.PropertyDescriptor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * @author Peter Lin
 *     <p>Definstance will assert an object instance using Rete.assert(Object).
 */
public class DefinstanceFunction implements Function {

    /** */
    public static final String DEFINSTANCE = "definstance";

    public DefinstanceFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.STRING;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        String asrt = "";
        Object instance = null;
        if (params.length >= 1 && params[0] != null) {
            if (params[0] instanceof FunctionParam2 call
                    && engine.findDefclassByName(call.getFunctionName()) == null) {
                // not (class (property value)...) but a call that gives the object, (new class)
                instance = call.getValue(engine, ValueType.OBJECT);
            } else if (params[0] instanceof FunctionParam2) {
                instance = build(engine, (FunctionParam2) params[0]);
            } else if (params[0] instanceof BoundParam) {
                instance = ((BoundParam) params[0]).getValue(engine, ValueType.OBJECT);
            } else if (params[0] instanceof ValueParam) {
                String classname = params[0].getStringValue();
                Defclass defclass = engine.findDefclassByName(classname);
                if (defclass != null) {
                    instance = newInstance(defclass);
                }
            }
            String template = null;
            if (params.length == 2 && params[1].getStringValue() != null) {
                template = params[1].getStringValue();
            }
            if (instance == null) {
                throw new IllegalArgumentException("definstance: no object to assert");
            }
            try {
                // a dynamic shadow fact: a bean with listener methods is listened to and any
                // object can be refreshed with modify (a static fact never saw a change)
                engine.assertObject(instance, template, false, true);
                asrt = "true";
            } catch (AssertException e) {
                // an error, as in CLIPS (it answered false, or TRUE for an undeclared class)
                throw new IllegalArgumentException("definstance: " + e.getMessage(), e);
            }
        } else {
            asrt = "false";
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        DefaultReturnValue rv = new DefaultReturnValue(ValueType.STRING, asrt);
        ret.addReturnValue(rv);
        return ret;
    }

    /** The object of (class (property value)...); a value may be a call or a variable. */
    private static Object build(Rete engine, FunctionParam2 spec) {
        Defclass defclass = engine.findDefclassByName(spec.getFunctionName());
        Object instance = newInstance(defclass);
        Parameter[] properties = spec.getParameters();
        for (int idx = 0; properties != null && idx < properties.length; idx++) {
            if (!(properties[idx] instanceof FunctionParam2 property)) {
                throw new IllegalArgumentException(
                        "definstance: expected (property value) after " + spec.getFunctionName());
            }
            defclass.setFieldValue(
                    column(defclass, property.getFunctionName()),
                    instance,
                    value(engine, property));
        }
        return instance;
    }

    /** The one value of a property, or several as a list, lists among them spliced in. */
    private static Object value(Rete engine, FunctionParam2 property) {
        Parameter[] params = property.getParameters();
        if (params == null || params.length == 0) {
            throw new IllegalArgumentException(
                    "definstance: no value for the property " + property.getFunctionName());
        }
        List<Object> values = new ArrayList<>();
        for (Parameter param : params) {
            if (param instanceof FunctionParam2 call) {
                call.setEngine(engine);
            }
            Object value = param.getValue(engine, ValueType.OBJECT);
            if (params.length == 1) {
                return value;
            } else if (value instanceof Object[] list) {
                values.addAll(Arrays.asList(list));
            } else {
                values.add(value);
            }
        }
        return values.toArray();
    }

    private static int column(Defclass defclass, String property) {
        PropertyDescriptor[] properties = defclass.getPropertyDescriptors();
        for (int idx = 0; idx < properties.length; idx++) {
            if (properties[idx].getName().equals(property)) {
                return idx;
            }
        }
        throw new IllegalArgumentException(
                "definstance: "
                        + defclass.getClassObject().getName()
                        + " has no property "
                        + property);
    }

    private static Object newInstance(Defclass defclass) {
        try {
            return defclass.getClassObject().getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException(
                    "definstance: cannot make a "
                            + defclass.getClassObject().getName()
                            + ": "
                            + (e.getCause() == null ? e : e.getCause()),
                    e);
        }
    }

    public String getName() {
        return DEFINSTANCE;
    }

    /** The function expects a single BoundParam that is an object binding */
    public Class<?>[] getParameter() {
        return new Class<?>[] {BoundParam.class, ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            return buf.toString();
        } else {
            return "(definstance <object instance> <template name>)";
        }
    }
}
