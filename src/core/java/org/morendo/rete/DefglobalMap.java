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

    public DefglobalMap(Rete engine) {
        super();
        variables = engine.newMap();
    }

    /**
     * The current implementation doesn't check and simply puts the new defglobal into the
     * underlying HashMap
     *
     * @param name
     * @param value
     */
    /** The values the defglobal constructs gave, which (reset) restores. */
    private final Map<String, Object> initialValues = new java.util.LinkedHashMap<>();

    /** A defglobal construct: the variable and the value reset goes back to. */
    public void defineDefglobal(String name, Object value) {
        this.initialValues.put(name, value);
        this.variables.put(name, value);
    }

    /** A new value, from bind. */
    public void declareDefglobal(String name, Object value) {
        this.variables.put(name, value);
    }

    /** Puts every defglobal back to the value its construct gave (CLIPS reset). */
    public void resetValues() {
        this.variables.putAll(this.initialValues);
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

    public void removeDefglobal(String name) {
        this.initialValues.remove(name);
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
