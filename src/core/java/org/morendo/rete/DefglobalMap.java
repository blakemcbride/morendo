/*
 * Copyright 2002-2010 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://jamocha.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.rete;

import java.util.Iterator;
import java.util.Map;

/**
 * @author Peter Lin
 *     <p>The purpose of DefglobalMap is to centralize the handling of defglobals in a convienant
 *     class that can be serialized easily from one engine to another.
 */
public class DefglobalMap {

    /** */
    /** later on we should replace this and have it */
    private Map<String, Object> variables = null;

    private final Rete engine;

    public DefglobalMap(Rete engine) {
        super();
        this.engine = engine;
        variables = engine.newMap();
    }

    /** The values the defglobal constructs gave, which (reset) restores. */
    private final Map<String, Object> initialValues = new java.util.LinkedHashMap<>();

    /** The expressions (calls, globals) of the constructs, which (reset) evaluates again. */
    private final Map<String, Parameter> expressions = new java.util.HashMap<>();

    /** A defglobal construct: the variable and the value reset goes back to. */
    public void defineDefglobal(String name, Object value) {
        defineDefglobal(name, value, null);
    }

    /**
     * A defglobal construct whose value is an expression: (reset) evaluates it again, as CLIPS does
     * ((gensym*) and (random ...) kept their first value).
     */
    public void defineDefglobal(String name, Object value, Parameter expression) {
        this.initialValues.put(name, value);
        if (expression != null) {
            this.expressions.put(name, expression);
        } else {
            this.expressions.remove(name);
        }
        this.variables.put(name, value);
    }

    /** A new value, from bind. */
    public void declareDefglobal(String name, Object value) {
        this.variables.put(name, value);
    }

    /**
     * Puts every defglobal back to the value its construct gave (CLIPS reset), evaluating an
     * expression again, in definition order so one global may read an earlier one.
     */
    public void resetValues() {
        for (String name : this.initialValues.keySet()) {
            resetValue(name);
        }
    }

    /**
     * Puts one defglobal back to the value its construct gave and answers the value; a variable
     * without a construct is taken out, and the answer is null.
     */
    public Object resetValue(String name) {
        if (!this.initialValues.containsKey(name)) {
            this.variables.remove(name);
            return null;
        }
        Parameter expression = this.expressions.get(name);
        Object value =
                expression != null
                        ? expression.getValue(this.engine, ValueType.OBJECT)
                        : this.initialValues.get(name);
        value = value == null ? Symbol.NIL : value;
        this.variables.put(name, value);
        return value;
    }

    /** The constructs and the values of all variables at one moment. */
    public static final class Snapshot {
        private final Map<String, Object> initialValues;
        private final Map<String, Parameter> expressions;
        private final Map<String, Object> variables;

        private Snapshot(DefglobalMap map) {
            this.initialValues = new java.util.LinkedHashMap<>(map.initialValues);
            this.expressions = new java.util.HashMap<>(map.expressions);
            this.variables = new java.util.LinkedHashMap<>(map.variables);
        }
    }

    public Snapshot snapshot() {
        return new Snapshot(this);
    }

    /**
     * Puts the constructs and the values back: a variable made since is gone, the ones bound on the
     * top level included.
     */
    public void restore(Snapshot snapshot) {
        clear();
        this.initialValues.putAll(snapshot.initialValues);
        this.expressions.putAll(snapshot.expressions);
        this.variables.putAll(snapshot.variables);
    }

    /** Takes out every defglobal, for (clear): they used to keep their values. */
    public void clear() {
        this.initialValues.clear();
        this.expressions.clear();
        this.variables.clear();
    }

    /**
     * The current implementation calls HashMap.get(key). if the key and value aren't in the
     * HashMap, it returns null.
     *
     * @param name
     * @return
     */
    public Object getValue(String name) {
        return this.variables.get(name);
    }

    /** Whether the variable has a value, were it null. */
    public boolean isDefined(String name) {
        return this.variables.containsKey(name);
    }

    public void removeDefglobal(String name) {
        this.initialValues.remove(name);
        this.expressions.remove(name);
        this.variables.remove(name);
    }

    public Iterator<?> getValueIterator() {
        return this.variables.values().iterator();
    }

    /**
     * Convienance method for iterating over the entries in the HashMap and printing it out. The
     * implementation prints the String key and calls Object.toString() for the value.
     *
     * @param engine
     */
    public void printDefglobals(Rete engine) {
        for (String key : this.variables.keySet()) {
            Object val = this.variables.get(key);
            engine.writeMessage(key + "=" + val.toString());
        }
    }
}
