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

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;

/**
 * @author Christian Ebert
 *     <p>Creates a Java Object and returns it.
 */
public class NewFunction implements Function {

    /** */
    public static final String NEW = "new";

    private ClassnameResolver classnameResolver;

    public NewFunction(ClassnameResolver classnameResolver) {
        super();
        this.classnameResolver = classnameResolver;
    }

    /**
     * (new classname arg...): the public constructor whose parameters take the arguments best, as
     * call chooses a method. An unknown class, no constructor or one that throws is an error (they
     * used to answer nil, or print a stack trace).
     */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length == 0) {
            throw new IllegalArgumentException("new: expects a class name");
        }
        String classname = String.valueOf(params[0].getValue(engine, ValueType.STRING));
        Object[] args = new Object[params.length - 1];
        for (int idx = 1; idx < params.length; idx++) {
            args[idx - 1] = params[idx].getValue(engine, ValueType.OBJECT);
        }
        Class<?> cls;
        try {
            cls = classnameResolver.resolveClass(classname);
        } catch (ClassNotFoundException e) {
            throw new IllegalArgumentException("new: no class " + classname, e);
        }
        Constructor<?> ctor =
                ReflectionUtil.bestMatch(java.util.Arrays.asList(cls.getConstructors()), args);
        if (ctor == null) {
            throw new IllegalArgumentException(
                    "new: "
                            + classname
                            + " has no public constructor taking "
                            + java.util.Arrays.toString(args));
        }
        Object o;
        try {
            o = ctor.newInstance(ReflectionUtil.convertArgs(ctor, args));
        } catch (InvocationTargetException e) {
            throw new IllegalArgumentException(
                    "new: " + classname + " failed: " + e.getCause(), e.getCause());
        } catch (InstantiationException | IllegalAccessException e) {
            throw new IllegalArgumentException("new: cannot create a " + classname, e);
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.OBJECT, o));
        return ret;
    }

    public String getName() {
        return NEW;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public ValueType getReturnType() {
        return ValueType.OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(new");
            for (int idx = 0; idx < params.length; idx++) {
                if (params[idx] instanceof BoundParam) {
                    BoundParam bp = (BoundParam) params[idx];
                    buf.append(" ?" + bp.getVariableName());
                } else if (params[idx] instanceof ValueParam) {
                    buf.append(" " + params[idx].getStringValue());
                } else {
                    buf.append(" " + params[idx].getStringValue());
                }
            }
            buf.append(")");
            return buf.toString();
        } else {
            return "(new (<literal> | <binding> | <value>)+)\n";
        }
    }
}
