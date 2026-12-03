/*
 * Copyright 2026 Blake McBride
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.rete.functions;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * A built-in function written as a lambda: its name, the type of its value, a usage line and a
 * body. The body answers the value, or a ReturnVector of its own (an empty one for no value).
 */
public final class SimpleFunction implements Function {

    /** The function's work: the arguments in, the value out. */
    @FunctionalInterface
    public interface Body {
        Object apply(Rete engine, Parameter[] params);
    }

    private final String name;
    private final ValueType type;
    private final String usage;
    private final Body body;

    public SimpleFunction(String name, ValueType type, String usage, Body body) {
        this.name = name;
        this.type = type;
        this.usage = usage;
        this.body = body;
    }

    public String getName() {
        return this.name;
    }

    public ValueType getReturnType() {
        return this.type;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        Object value = this.body.apply(engine, params == null ? new Parameter[0] : params);
        if (value instanceof ReturnVector rv) {
            return rv;
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(this.type, value));
        return ret;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return this.usage;
    }
}
