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
package org.morendo.rete.functions.list;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** {@code (delete-member$ <list> <value>+)}: the list without every occurrence of the values. */
public class DeleteMemberFunction implements Function {

    public static final String DELETE_MEMBER = "delete-member$";

    public ValueType getReturnType() {
        return ValueType.ARRAY;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        Object[] result = new Object[0];
        if (params != null && params.length >= 2) {
            List<Object> out =
                    new ArrayList<>(Arrays.asList(Lists.list(engine, params[0], getName())));
            // a value that is a list goes where its fields stand one after the other, as in
            // CLIPS (each of its fields went)
            List<Object[]> drop = new ArrayList<>();
            int longest = 1;
            for (int idx = 1; idx < params.length; idx++) {
                drop.add(Lists.list(engine, params[idx]));
                longest = Math.max(longest, drop.get(idx - 1).length);
            }
            for (int idx = 0; idx < out.size(); idx++) {
                for (Object[] fields : drop) {
                    if (Lists.startsAt(out, idx, fields)) {
                        out.subList(idx, idx + fields.length).clear();
                        // what now stands together may be another one
                        idx = Math.max(-1, idx - longest);
                        break;
                    }
                }
            }
            result = out.toArray();
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.ARRAY, result));
        return ret;
    }

    public String getName() {
        return DELETE_MEMBER;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {Object[].class, Object[].class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(delete-member$ <list> <value>+)\n removes every occurrence of the values.";
    }
}
