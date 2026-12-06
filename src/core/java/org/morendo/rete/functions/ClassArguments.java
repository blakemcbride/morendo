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

import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;

import java.lang.reflect.InvocationTargetException;
import java.util.function.Consumer;

/** The Java classes named in a call of load-function, load-measure and the like. */
public final class ClassArguments {

    private ClassArguments() {}

    /**
     * Makes an instance of every class named and hands it over. One that cannot be loaded is
     * reported, and the others are loaded all the same.
     *
     * @return TRUE when there are classes and all were loaded (the last one decided, and a class
     *     that was not found counted as loaded)
     */
    public static <T> ReturnVector load(
            Rete engine, String function, Parameter[] params, Class<T> type, Consumer<T> declare) {
        boolean all = params != null && params.length > 0;
        if (params != null) {
            for (Parameter param : params) {
                String name = String.valueOf(param.getValue(engine, ValueType.STRING));
                String problem = load(name, type, declare);
                if (problem != null) {
                    engine.writeMessage(
                            function + ": " + problem + Constants.LINEBREAK,
                            Constants.DEFAULT_OUTPUT);
                    all = false;
                }
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, all));
        return ret;
    }

    /** Null, or why the class was not loaded. */
    private static <T> String load(String name, Class<T> type, Consumer<T> declare) {
        T instance;
        try {
            Class<?> found = Class.forName(name);
            if (!type.isAssignableFrom(found)) {
                return name + " is not a " + type.getName();
            }
            instance = type.cast(found.getDeclaredConstructor().newInstance());
        } catch (ClassNotFoundException e) {
            return "there is no class " + name;
        } catch (InvocationTargetException e) {
            return "cannot create a " + name + ": " + e.getCause();
        } catch (ReflectiveOperationException | LinkageError e) {
            return "cannot create a " + name + ": " + e;
        }
        declare.accept(instance);
        return null;
    }
}
