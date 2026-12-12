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

import org.morendo.parser.clips.CLIPSParser;
import org.morendo.rete.ClipsSource;
import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.TemplateUsage;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rete.util.IOUtilities;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * (derive-templates file+): defines a template for every fact name the files use that neither they
 * nor the engine define, with a single-field slot for each slot they mention, so that a rule file
 * written without templates can then be loaded with batch. The files are only read, not loaded.
 * Answers FALSE, with the reason printed, when a file cannot be read or does not parse.
 */
public class DeriveTemplatesFunction implements Function {

    public static final String DERIVE_TEMPLATES = "derive-templates";

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        Boolean done = Boolean.TRUE;
        if (params == null || params.length == 0) {
            done = Boolean.FALSE;
        } else {
            TemplateUsage usage = new TemplateUsage();
            // the files' own templates, functions and modules are defined here, not in the engine
            Rete scratch = new Rete();
            try {
                for (Parameter param : params) {
                    String location = String.valueOf(param.getValue(engine, ValueType.STRING));
                    try (InputStream in = IOUtilities.open(location)) {
                        usage.scan(scratch, in.readAllBytes(), location);
                    }
                }
                String templates =
                        usage.deftemplates(
                                name ->
                                        scratch.findTemplate(name) != null
                                                || engine.findTemplate(name) != null);
                if (!templates.isEmpty()) {
                    ClipsSource.load(
                            engine,
                            new CLIPSParser(
                                    engine,
                                    new ByteArrayInputStream(
                                            templates.getBytes(StandardCharsets.UTF_8))),
                            DERIVE_TEMPLATES);
                }
            } catch (IOException | IllegalArgumentException e) {
                engine.writeMessage(
                        DERIVE_TEMPLATES + ": " + e.getMessage() + Constants.LINEBREAK,
                        Constants.DEFAULT_OUTPUT);
                done = Boolean.FALSE;
            } finally {
                scratch.close();
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, done));
        return ret;
    }

    public String getName() {
        return DERIVE_TEMPLATES;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(derive-templates <file>+)";
    }
}
