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

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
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

import java.lang.reflect.InvocationTargetException;
import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * @author Peter Lin
 *     <p>Definstance will assert an object instance using Rete.assert(Object).
 */
public class DefinstanceFunction implements Function {

    /** */
    public static final String DEFINSTANCE = "definstance";

    private Logger log = LogManager.getLogger(DefinstanceFunction.class);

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
                FunctionParam2 func = (FunctionParam2) params[0];
                String classname = func.getFunctionName();
                try {
                    Defclass defclass = engine.findDefclassByName(classname);
                    if (defclass != null) {
                        instance = defclass.getClassObject().getDeclaredConstructor().newInstance();
                        Parameter[] parameters = func.getParameters();
                        for (int idx = 0; idx < parameters.length; idx++) {
                            if (parameters[idx] instanceof FunctionParam2) {
                                FunctionParam2 fp = (FunctionParam2) parameters[idx];
                                String slotname = fp.getFunctionName();
                                ValueParam paramVal = (ValueParam) fp.getParameters()[0];
                                Class<?> returnType =
                                        defclass.getReadMethod(slotname).getReturnType();
                                Object value = getTypedValue(paramVal, returnType);
                                defclass.getWriteMethod(slotname)
                                        .invoke(instance, new Object[] {value});
                            }
                        }
                    }
                } catch (InstantiationException
                        | IllegalAccessException
                        | IllegalArgumentException
                        | InvocationTargetException
                        | NoSuchMethodException
                        | SecurityException e) {
                    log.debug(e.toString(), e);
                }
            } else if (params[0] instanceof BoundParam) {
                instance = ((BoundParam) params[0]).getValue(engine, ValueType.OBJECT);
            } else if (params[0] instanceof ValueParam) {
                String classname = params[0].getStringValue();
                Defclass defclass = engine.findDefclassByName(classname);
                if (defclass != null) {
                    try {
                        instance = defclass.getClassObject().getDeclaredConstructor().newInstance();
                    } catch (InstantiationException
                            | IllegalAccessException
                            | IllegalArgumentException
                            | InvocationTargetException
                            | NoSuchMethodException
                            | SecurityException e) {
                        log.debug(e.toString(), e);
                    }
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

    protected Object getTypedValue(ValueParam param, Class<?> clzz) {
        if (clzz == String.class) {
            return param.getStringValue();
        } else if (clzz == int.class || clzz == Integer.class) {
            return Integer.valueOf(param.getIntValue());
        } else if (clzz == short.class || clzz == Short.class) {
            return Short.valueOf(param.getShortValue());
        } else if (clzz == float.class || clzz == Float.class) {
            return Float.valueOf(param.getFloatValue());
        } else if (clzz == long.class || clzz == Long.class) {
            return Long.valueOf(param.getLongValue());
        } else if (clzz == double.class || clzz == Double.class) {
            return Double.valueOf(param.getDoubleValue());
        } else if (clzz == BigDecimal.class) {
            return param.getBigDecimalValue();
        } else if (clzz == BigInteger.class) {
            return param.getBigIntegerValue();
        } else {
            return org.morendo.rete.Symbol.toJava(param.getValue());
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
