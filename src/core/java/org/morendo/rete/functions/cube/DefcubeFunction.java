/*
 * Copyright 2002-2009 Jamocha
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
package org.morendo.rete.functions.cube;

import org.morendo.rete.Constants;
import org.morendo.rete.Cube;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Defcube;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.RetractException;
import org.morendo.rule.Defrule;

/**
 * @author Peter Lin
 */
public class DefcubeFunction implements Function {

    /** */
    public static final String DEFCUBE = "defcube";

    public DefcubeFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        Boolean add = Boolean.FALSE;

        if (params != null && params.length == 1) {
            Defcube cube = (Defcube) params[0].getValue(engine, ValueType.OBJECT);
            Cube old = engine.getCube(cube.getName());
            if (old instanceof Defcube same
                    && cube.getSourceText() != null
                    && cube.getSourceText().equals(same.getSourceText())) {
                // the definition it has, as for a template
                return answer(true);
            }
            add = cube.compileCube(engine) && cube.validateUpdateRule(engine);
            if (add && old != null && !undefine(old, engine)) {
                return answer(false);
            }
            if (add) {
                Defrule rule = cube.getUpdateRule();
                // we have to add the update rule, so the engine will
                // populate the cube
                if (!engine.getRuleCompiler().addRule(rule)) {
                    return answer(false);
                }
                engine.declareCube(cube);
                engine.addCube(cube);
                try {
                    engine.assertObject(cube, null, false, true);
                } catch (AssertException e) {
                }
            }
        }
        return answer(add);
    }

    private static ReturnVector answer(boolean defined) {
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, defined));
        return ret;
    }

    /**
     * A new definition replaces the old one unless a rule or a query reads the cube, as for a
     * template. (It answered true, kept the old one and asserted a second cube fact.)
     */
    private static boolean undefine(Cube old, Rete engine) {
        boolean removed;
        try {
            removed = engine.undefineCube(old);
        } catch (RetractException e) {
            removed = false;
        }
        if (!removed) {
            engine.writeMessage(
                    "Cannot redefine defcube "
                            + old.getName()
                            + " while it is in use."
                            + Constants.LINEBREAK,
                    Constants.DEFAULT_OUTPUT);
        }
        return removed;
    }

    public String getName() {
        return DEFCUBE;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {Cube.class};
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return null;
    }
}
