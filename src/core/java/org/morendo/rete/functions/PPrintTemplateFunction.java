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
package org.morendo.rete.functions;

import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.Template;
import org.morendo.rete.ValueType;

/**
 * @author Peter Lin
 *     <p>PPrintTemplate stands for Pretty Print deftemplate. It does the same thing as
 *     (ppdeftemplate <deftemplate-name>) in CLIPS.
 */
public class PPrintTemplateFunction implements Function {

    /** */
    public static final String PPTEMPLATES = "ppdeftemplate";

    /** */
    public PPrintTemplateFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.RETURN_VOID;
    }

    /**
     * the function will printout one or more templates. This implementation is slightly different
     * than CLIPS in that it can take one or more template names. The definition in CLIPS beginners
     * guide states the function does the following: (ppdeftemplate &lt;deftemplate-name>)
     */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        // each template by name, in any module (M::name too); the filter was keyed by the
        // parameter, a symbol since names became symbols, and looked up by the template's
        // String name, so nothing printed; and it searched the focus module only
        if (params != null) {
            for (Parameter param : params) {
                String name = String.valueOf(param.getValue(engine, ValueType.STRING));
                Template tp = engine.findTemplate(name);
                if (tp == null) {
                    throw new IllegalArgumentException("ppdeftemplate: no template named " + name);
                }
                engine.writeMessage(tp.toPPString() + Constants.LINEBREAK, "t");
            }
        }
        return new DefaultReturnVector();
    }

    public String getName() {
        return PPTEMPLATES;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {String.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(ppdeftemplate <name>)";
    }
}
