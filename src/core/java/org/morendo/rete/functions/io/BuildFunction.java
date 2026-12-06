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
package org.morendo.rete.functions.io;

import org.morendo.parser.clips.CLIPSParser;
import org.morendo.parser.clips.ParseException;
import org.morendo.parser.clips.TokenMgrError;
import org.morendo.rete.ClipsSource;
import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Deftemplate;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rete.functions.DeffunctionFunction;
import org.morendo.rule.Defrule;

import java.io.Reader;
import java.io.StringReader;

/**
 * @author Peter Lin
 *     <p>Functional equivalent of (batch file.clp) in CLIPS and JESS.
 */
public class BuildFunction implements Function {

    /** */
    public static final String BUILD = "build";

    /** */
    public BuildFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    /**
     * method will attempt to load one or more files. If batch is called without any parameters, the
     * function does nothing and just returns.
     */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        DefaultReturnVector rv = new DefaultReturnVector();
        if (params != null && params.length == 1) {
            String input = params[0].getStringValue();
            StringReader reader = new StringReader(input);
            this.parse(engine, reader, rv);
            reader.close();
        }
        return rv;
    }

    /** A rule, a template, a deffunction or another def... construct. */
    private static boolean isConstruct(Object expr) {
        return expr instanceof Defrule
                || expr instanceof Deftemplate
                || expr instanceof DeffunctionFunction
                || (expr instanceof Function f
                        && f.getName() != null
                        && f.getName().startsWith("def"));
    }

    /** Defines the constructs read and adds the answer to rv. */
    public void parse(Rete engine, Reader reader, DefaultReturnVector rv) {
        try {
            CLIPSParser parser = new CLIPSParser(engine, reader);
            Object expr = null;
            boolean constructs = true;
            while ((expr = parser.basicExpr()) != null) {
                if (!isConstruct(expr)) {
                    // build defines constructs only, as in CLIPS: (build "(+ 1 2)") ran the
                    // call and answered TRUE
                    constructs = false;
                } else {
                    constructs &= ClipsSource.execute(engine, expr);
                }
            }
            if (rv != null) {
                rv.addReturnValue(new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, constructs));
            }
        } catch (ParseException | TokenMgrError e) {
            engine.writeMessage(e.getMessage() + Constants.LINEBREAK, Constants.DEFAULT_OUTPUT);
            if (rv != null) {
                // (it had no answer at all)
                rv.addReturnValue(new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, false));
            }
        }
    }

    public String getName() {
        return BUILD;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(build)";
    }
}
