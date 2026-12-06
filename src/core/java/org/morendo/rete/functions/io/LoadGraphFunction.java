/*
 * Copyright 2002-2006 Peter Lin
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
import org.morendo.rete.BoundParam;
import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Deffact;
import org.morendo.rete.Deftemplate;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rete.util.IOUtilities;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * @author Peter Lin
 *     <p>LoadGraph is designed to load graph data that uses the built-in graph model. The function
 *     returns a list of facts, which can be bound to a variable. Once the graph data is loaded, you
 *     can use it with a graph query.
 */
public class LoadGraphFunction implements Function {

    /** */
    public static final String LOAD = "load-graph";

    /** */
    public LoadGraphFunction() {
        super();
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        DefaultReturnVector rv = new DefaultReturnVector();
        // boolean loaded = true; Unused
        List<Deffact> facts = new ArrayList<>();
        if (params != null && params.length > 0) {
            for (int idx = 0; idx < params.length; idx++) {
                String input = null;
                if (params[idx] instanceof ValueParam vp) {
                    input = vp.getStringValue();
                } else if (params[idx] instanceof BoundParam bp) {
                    Object value = bp.getValue(engine, ValueType.STRING);
                    input = value == null ? null : value.toString();
                }
                if (input == null) {
                    continue;
                }
                input = input.replace('\\', '/');
                // check to see if the path is an absolute windows path
                // or absolute unix path
                if (input.indexOf(":") < 0 && !input.startsWith("/") && !input.startsWith("./")) {
                    input = "./" + input;
                }
                // closed however the load ends (it was never closed)
                try (InputStream inStream = getInputStream(input)) {
                    CLIPSParser parser = new CLIPSParser(inStream);
                    List<?> data = parser.loadExpr();
                    for (Object val : data) {
                        ValueParam[] vp = (ValueParam[]) val;
                        // any module's template, as load-facts finds it (Node and Edge live in
                        // MAIN: a NullPointerException with another module in focus)
                        String name = vp[0].getStringValue();
                        if (!(engine.findTemplate(name) instanceof Deftemplate tmpl)) {
                            engine.writeMessage(
                                    "load-graph: no template named " + name + Constants.LINEBREAK,
                                    Constants.DEFAULT_OUTPUT);
                            continue;
                        }
                        Deffact fact = (Deffact) tmpl.createFact((Object[]) vp[1].getValue(), -1);
                        facts.add(fact);
                        // engine.assertFact(fact);
                    }
                } catch (FileNotFoundException e) {
                    // loaded = false;
                    engine.writeMessage(
                            e.getMessage() + Constants.LINEBREAK, Constants.DEFAULT_OUTPUT);
                } catch (ParseException | TokenMgrError e) {
                    // loaded = false;
                    engine.writeMessage(
                            e.getMessage() + Constants.LINEBREAK, Constants.DEFAULT_OUTPUT);
                } catch (IOException e) {
                    // loaded = false;
                    engine.writeMessage(
                            e.getMessage() + Constants.LINEBREAK, Constants.DEFAULT_OUTPUT);
                }
            }
        } /* else {
          	loaded = false;
          } */
        Deffact[] farray = new Deffact[facts.size()];
        farray = facts.toArray(farray);
        DefaultReturnValue drv = new DefaultReturnValue(ValueType.OBJECT, farray);
        rv.addReturnValue(drv);
        return rv;
    }

    public String getName() {
        return LOAD;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class};
    }

    public static InputStream getInputStream(String input)
            throws FileNotFoundException, IOException {
        InputStream inStream = null;
        inStream = IOUtilities.open(input);
        return inStream;
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            buf.append("(load-graph");
            for (int idx = 0; idx < params.length; idx++) {
                if (params[idx] instanceof BoundParam) {
                    BoundParam bp = (BoundParam) params[idx];
                    buf.append(" ?" + bp.getVariableName());
                } else if (params[idx] instanceof ValueParam) {
                    buf.append(" \"" + params[idx].getStringValue() + "\"");
                }
            }
            buf.append(")");
            return buf.toString();
        } else {
            return "(load-graph <filename>)\n"
                    + "Command description:\n"
                    + "\tLoad the file <filename>.";
        }
    }
}
