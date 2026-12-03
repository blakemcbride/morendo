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

import org.morendo.rete.Function;
import org.morendo.rete.FunctionGroup;
import org.morendo.rete.Rete;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Peter Lin
 *     <p>IO Functions will initialize the IO related functions like printout, batch, etc.
 */
public class IOFunctions implements FunctionGroup {

    /** */
    private ArrayList<Function> funcs = new ArrayList<>();

    /** */
    public IOFunctions() {
        super();
    }

    public String getName() {
        return (IOFunctions.class.getSimpleName());
    }

    public void loadFunctions(Rete engine) {
        BatchFunction b = new BatchFunction();
        engine.declareFunction(b);
        funcs.add(b);
        BatchObjectsFunction bobj = new BatchObjectsFunction();
        engine.declareFunction(bobj);
        funcs.add(bobj);
        BatchStaticObjectsFunction bstobj = new BatchStaticObjectsFunction();
        engine.declareFunction(bstobj);
        funcs.add(bstobj);
        BuildFunction build = new BuildFunction();
        engine.declareFunction(build);
        funcs.add(build);
        LoadFactsFunction load = new LoadFactsFunction();
        engine.declareFunction(load);
        funcs.add(load);
        LoadStreamFunction stream = new LoadStreamFunction();
        engine.declareFunction(stream);
        funcs.add(stream);
        PrintFunction pf = new PrintFunction();
        engine.declareFunction(pf);
        funcs.add(pf);
        // CLIPS 6.4's print and println: printout to t, println ending the line
        for (boolean line : new boolean[] {false, true}) {
            org.morendo.rete.functions.SimpleFunction print =
                    new org.morendo.rete.functions.SimpleFunction(
                            line ? "println" : "print",
                            org.morendo.rete.ValueType.OBJECT,
                            line
                                    ? "(println <expression>*)\n Prints to t and ends the line."
                                    : "(print <expression>*)\n Prints to t.",
                            (e, p) -> {
                                java.util.List<org.morendo.rete.Parameter> args =
                                        new java.util.ArrayList<>();
                                args.add(
                                        new org.morendo.rete.ValueParam(
                                                org.morendo.rete.ValueType.SYMBOL,
                                                org.morendo.rete.Symbol.of("t")));
                                args.addAll(java.util.Arrays.asList(p));
                                if (line) {
                                    args.add(
                                            new org.morendo.rete.ValueParam(
                                                    org.morendo.rete.ValueType.SYMBOL,
                                                    org.morendo.rete.Symbol.of("crlf")));
                                }
                                return pf.executeFunction(
                                        e, args.toArray(new org.morendo.rete.Parameter[0]));
                            });
            engine.declareFunction(print);
            funcs.add(print);
        }
        LoadGraphFunction lgf = new LoadGraphFunction();
        engine.declareFunction(lgf);
        funcs.add(lgf);
        for (Function f :
                new Function[] {
                    new ReadCommandFunction(),
                    new ReadFunction(),
                    new ReadlineFunction(),
                    new OpenFunction(),
                    new CloseFunction()
                }) {
            engine.declareFunction(f);
            funcs.add(f);
        }
    }

    public List<Function> listFunctions() {
        return funcs;
    }
}
