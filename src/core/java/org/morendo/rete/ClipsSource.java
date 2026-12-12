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
package org.morendo.rete;

import org.morendo.parser.clips.CLIPSParser;
import org.morendo.parser.clips.ParseException;
import org.morendo.parser.clips.TokenMgrError;
import org.morendo.rule.Defrule;

import java.io.StringWriter;
import java.util.Iterator;
import java.util.Set;

/** Runs what the parser reads from CLIPS source, and tells whether it did what it says. */
public final class ClipsSource {

    /**
     * The functions that define or load something and answer FALSE when they could not. (defglobal
     * answers the variable's value.)
     */
    private static final Set<String> DEFINING =
            Set.of(
                    "defrule",
                    "deftemplate",
                    "deffacts",
                    "deffunction",
                    "defquery",
                    "defgraphquery",
                    "defcube",
                    "defclass",
                    "defmodule",
                    "batch",
                    "derive-templates",
                    "batch-objects",
                    "batch-static-objects",
                    "load-facts",
                    "load-stream",
                    "load-function",
                    "load-function-group",
                    "load-measure",
                    "load-measure-group");

    private ClipsSource() {}

    /**
     * Runs one expression. False when it is a construct that was not defined, a rule that calls an
     * unknown function for one, or a file that did not load; the reason is in the engine's output.
     */
    public static boolean execute(Rete engine, Object expression) {
        if (expression instanceof Defrule rule) {
            return engine.getRuleCompiler().addRule(rule);
        } else if (expression instanceof Deftemplate template) {
            engine.getCurrentFocus().addTemplate(template, engine, engine.getWorkingMemory());
        } else if (expression instanceof Function function) {
            ReturnVector answer = function.executeFunction(engine, null);
            return !(isDefining(function) && answersFalse(answer));
        }
        return true;
    }

    private static boolean isDefining(Function function) {
        return function instanceof org.morendo.rete.functions.DeffunctionFunction
                || (function.getName() != null && DEFINING.contains(function.getName()));
    }

    /** One FALSE is enough: batch answers one value for each file. */
    private static boolean answersFalse(ReturnVector answer) {
        if (answer != null) {
            Iterator<?> values = answer.getIterator();
            while (values.hasNext()) {
                if (values.next() instanceof ReturnValue value
                        && Boolean.FALSE.equals(value.getValue())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Runs the whole source, or throws at the first expression that does not parse, fails or is a
     * construct that cannot be defined.
     *
     * @param origin where the source is from, for the message
     * @throws IllegalArgumentException with the reason, for source that does not parse or define
     *     what it says; an exception of a function it calls comes as it is
     */
    public static void load(Rete engine, CLIPSParser parser, String origin) {
        // the reason a construct was not defined goes to the engine's output
        StringWriter output = new StringWriter();
        String name = "clips-source-" + System.identityHashCode(output);
        engine.addPrintWriter(name, output);
        try {
            Object expression;
            while ((expression = parser.basicExpr()) != null) {
                output.getBuffer().setLength(0);
                if (!execute(engine, expression)) {
                    String reason = output.toString().strip();
                    if (reason.isEmpty() && expression instanceof Function function) {
                        reason = function.getName() + " answered FALSE";
                    }
                    throw new IllegalArgumentException(origin + ": " + reason);
                }
            }
        } catch (ParseException | TokenMgrError e) {
            throw new IllegalArgumentException(origin + ": " + e.getMessage(), e);
        } finally {
            engine.removePrintWriter(name);
        }
    }
}
