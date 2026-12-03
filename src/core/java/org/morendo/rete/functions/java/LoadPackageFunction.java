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
import org.morendo.rete.FunctionGroup;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * @author Christian Ebert
 *     <p>Creates a Java Object and returns it.
 */
public class LoadPackageFunction implements Function {

    /** */
    public static final String FUNCTION_NAME = "load-package";

    private ClassnameResolver classnameResolver;

    public LoadPackageFunction(ClassnameResolver classnameResolver) {
        super();
        this.classnameResolver = classnameResolver;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length != 1) {
            throw new IllegalArgumentException(getName() + ": expected a package or class name");
        }
        String name = String.valueOf(params[0].getValue(engine, ValueType.STRING)).trim();
        // a function group is loaded; any other class, and a package, is imported so that new,
        // member and instanceof take its short names (only a function group was taken: (load-
        // package java.util) failed with "Class java.util could not be found")
        try {
            if (name.endsWith(".*")) {
                classnameResolver.addImport(name);
            } else {
                Class<?> found = null;
                try {
                    found = Class.forName(name);
                } catch (ClassNotFoundException e) {
                    // not a class: a package
                }
                if (found == null) {
                    classnameResolver.addImport(name + ".*");
                } else if (FunctionGroup.class.isAssignableFrom(found)) {
                    engine.declareFunctionGroup(
                            (FunctionGroup) found.getDeclaredConstructor().newInstance());
                } else {
                    classnameResolver.addImport(name);
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException(getName() + ": " + e.getMessage(), e);
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, Boolean.TRUE));
        return ret;
    }

    public String getName() {
        return FUNCTION_NAME;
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
            buf.append("(load-package");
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
            return "(load-package <classname>)\n";
        }
    }
}
