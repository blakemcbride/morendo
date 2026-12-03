/*
 * Copyright 2002-2007 Peter Lin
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
package org.morendo.rete.util;

import org.morendo.rete.BindValue;
import org.morendo.rete.Binding;
import org.morendo.rete.Binding2;
import org.morendo.rete.EqHashIndex;
import org.morendo.rete.Fact;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class NodeUtils {
    /**
     * get the values from the left side for nodes that do not have joins with !=
     *
     * @param facts
     * @return
     */
    /**
     * The key a cubequery node caches a tuple's result under: the values of its equality bindings
     * and of every threshold it reads from the tuple. Two tuples that differed only in a threshold,
     * (> ?a ?m), shared one result.
     */
    public static EqHashIndex cubeKey(Binding[] binds, Binding[] numericBindings, Fact[] facts) {
        Object[] values = getLeftValues(binds, facts);
        if (numericBindings != null && numericBindings.length > 0) {
            List<Object> all = new ArrayList<>(Arrays.asList(values));
            for (Binding b : numericBindings) {
                if (!(b instanceof Binding2 b2) || b2.getQueryValue() == null) {
                    all.add(b.leftValue(facts));
                }
            }
            values = all.toArray();
        }
        return new EqHashIndex(values);
    }

    public static Object[] getLeftValues(Binding[] binds, Fact[] facts) {
        Object[] vals = new Object[binds.length];
        for (int idx = 0; idx < binds.length; idx++) {
            vals[idx] = binds[idx].leftValue(facts);
        }
        return vals;
    }

    /**
     * convienance method for getting the values based on the bindings for nodes that do not have !=
     *
     * @param ft
     * @return
     */
    public static Object[] getRightValues(Binding[] binds, Fact ft) {
        Object[] vals = new Object[binds.length];
        for (int idx = 0; idx < binds.length; idx++) {
            vals[idx] = ft.getSlotValue(binds[idx].getRightIndex());
        }
        return vals;
    }

    /**
     * convienance method for getting the values based on the bindings
     *
     * @param ft
     * @return
     */
    public static BindValue[] getRightBindValues(Binding[] binds, Fact ft) {
        BindValue[] vals = new BindValue[binds.length];
        for (int idx = 0; idx < binds.length; idx++) {
            vals[idx] =
                    new BindValue(
                            ft.getSlotValue(binds[idx].getRightIndex()), binds[idx].negated());
        }
        return vals;
    }

    /**
     * get the values from the left side
     *
     * @param facts
     * @return
     */
    public static BindValue[] getLeftBindValues(Binding[] binds, Fact[] facts) {
        BindValue[] vals = new BindValue[binds.length];
        for (int idx = 0; idx < binds.length; idx++) {
            vals[idx] = new BindValue(binds[idx].leftValue(facts), binds[idx].negated());
        }
        return vals;
    }
}
