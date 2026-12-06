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
package org.morendo.rete;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class Defdimension implements CubeDimension {

    private String name;
    private boolean joined = false;
    private boolean autoIndex = false;
    private Binding binding = null;
    private List<Deftemplate> deftemplates = new ArrayList<>();
    private String variableName;
    private Map<Object, Object> tokenIndex = null;
    private boolean profile = false;
    private final Rete engine;

    /** The rows of the cube, indexed when the index is switched on. */
    private java.util.function.Supplier<java.util.Collection<Index>> rows = null;

    public Defdimension(Rete engine) {
        super();
        this.engine = engine;
        tokenIndex = engine.newLocalMap();
    }

    public void setRows(java.util.function.Supplier<java.util.Collection<Index>> rows) {
        this.rows = rows;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public boolean isJoined() {
        return joined;
    }

    public void setJoined(boolean joined) {
        this.joined = joined;
    }

    public List<Deftemplate> getDeftemplates() {
        return deftemplates;
    }

    public void setDeftemplates(List<Deftemplate> deftemplates) {
        this.deftemplates = deftemplates;
    }

    public Binding getBinding() {
        return binding;
    }

    public void setBinding(Binding binding) {
        this.binding = binding;
    }

    public String getVariableName() {
        return variableName;
    }

    public void setVariableName(String variableName) {
        this.variableName = variableName;
    }

    public boolean isAutoIndex() {
        return autoIndex;
    }

    /**
     * Switching the index on indexes the rows the cube already holds: a cubequery rule or an
     * index-dimension after the data used to find nothing, since only rows added later were
     * indexed. Switching it off drops the index.
     */
    public void setAutoIndex(boolean autoIndex) {
        if (autoIndex && !this.autoIndex && this.rows != null) {
            for (Index index : this.rows.get()) {
                indexData(index, this.engine);
            }
        } else if (!autoIndex) {
            this.tokenIndex.clear();
        }
        this.autoIndex = autoIndex;
    }

    /**
     * Current implementation gets the value for the left row + column and creates a token index.
     * This is inspired by sybase IQ, which is a column based database.
     */
    public void indexData(Index index, Rete engine) {
        if (profile) {
            engine.getProfileStats().startCubeIndex();
            Object key = keyOf(index);
            @SuppressWarnings("unchecked")
            Map<Object, Object> value = (Map<Object, Object>) this.tokenIndex.get(key);
            if (value == null) {
                value = engine.newLocalMap();
                this.tokenIndex.put(key, value);
            }
            value.put(index, index);
            engine.getProfileStats().endCubeIndex();
        } else {
            Object key = keyOf(index);
            @SuppressWarnings("unchecked")
            Map<Object, Object> value = (Map<Object, Object>) this.tokenIndex.get(key);
            if (value == null) {
                value = engine.newLocalMap();
                this.tokenIndex.put(key, value);
            }
            value.put(index, index);
        }
    }

    /**
     * The index key of a row: the dimension's value normalized as the engine compares values
     * ({@link Evaluate#key}), so 1, 1.0 and "1" style differences and DATE values look up the same
     * entry (lookups used toString() against raw keys and missed numbers and dates).
     */
    private Object keyOf(Index index) {
        return Evaluate.key(
                index.getFacts()[this.binding.leftrow].getSlotValue(this.binding.leftIndex));
    }

    @Override
    public void removeData(Index index) {
        Object key = keyOf(index);
        @SuppressWarnings("unchecked")
        Map<Object, Object> value = (Map<Object, Object>) this.tokenIndex.get(key);
        if (value != null) {
            value.remove(index);
            if (value.isEmpty()) {
                this.tokenIndex.remove(key);
            }
        }
    }

    public boolean profile() {
        return this.profile;
    }

    public void setProfile(boolean profile) {
        this.profile = profile;
    }

    @SuppressWarnings("unchecked")
    public Map<Object, Object> getData(Object value, boolean negated) {
        Object wanted = Evaluate.key(value);
        if (!negated) {
            return (Map<Object, Object>) tokenIndex.get(wanted);
        } else {
            Map<Object, Object> results = new HashMap<>();
            Iterator<Object> keyIterator = this.tokenIndex.keySet().iterator();
            while (keyIterator.hasNext()) {
                // any key type (the String cast threw for numbers and dates)
                Object key = keyIterator.next();
                if (!key.equals(wanted)) {
                    Map<Object, Object> values = (Map<Object, Object>) this.tokenIndex.get(key);
                    results.putAll(values);
                }
            }
            return results;
        }
    }

    /**
     * The rows whose value compares so with the value: equal or not to any, ordered by a number.
     */
    public Map<Object, Object> getData(Object value, Operator operator) {
        if (operator == Operator.EQUAL || operator == Operator.NOTEQUAL) {
            return getData(value, operator == Operator.NOTEQUAL);
        }
        Object normalized = Evaluate.key(value);
        if (normalized instanceof Number n) {
            switch (operator) {
                case GREATER:
                    return queryGreater(n);
                case LESS:
                    return queryLesser(n);
                case GREATEREQUAL:
                    return queryGreaterEqual(n);
                case LESSEQUAL:
                    return queryLesserEqual(n);
                default:
                    return null;
            }
        } else {
            return null;
        }
    }

    protected Map<Object, Object> queryGreater(Number value) {
        Map<Object, Object> matches = new HashMap<>();
        Iterator<Object> keyIterator = this.tokenIndex.keySet().iterator();
        while (keyIterator.hasNext()) {
            Object key = keyIterator.next();
            if (key instanceof Number v) {
                if (Evaluate.evaluateGreater(v, value)) {
                    @SuppressWarnings("unchecked")
                    Map<Object, Object> data = (Map<Object, Object>) tokenIndex.get(key);
                    matches.putAll(data);
                }
            }
        }
        if (matches.size() > 0) {
            return matches;
        } else {
            return null;
        }
    }

    protected Map<Object, Object> queryLesser(Number value) {
        Map<Object, Object> matches = new HashMap<>();
        Iterator<Object> keyIterator = this.tokenIndex.keySet().iterator();
        while (keyIterator.hasNext()) {
            Object key = keyIterator.next();
            if (key instanceof Number v) {
                if (Evaluate.evaluateLess(v, value)) {
                    @SuppressWarnings("unchecked")
                    Map<Object, Object> data = (Map<Object, Object>) tokenIndex.get(key);
                    matches.putAll(data);
                }
            }
        }
        if (matches.size() > 0) {
            return matches;
        } else {
            return null;
        }
    }

    protected Map<Object, Object> queryGreaterEqual(Number value) {
        Map<Object, Object> matches = new HashMap<>();
        Iterator<Object> keyIterator = this.tokenIndex.keySet().iterator();
        while (keyIterator.hasNext()) {
            Object key = keyIterator.next();
            if (key instanceof Number v) {
                if (Evaluate.evaluateGreaterEqual(v, value)) {
                    @SuppressWarnings("unchecked")
                    Map<Object, Object> data = (Map<Object, Object>) tokenIndex.get(key);
                    matches.putAll(data);
                }
            }
        }
        if (matches.size() > 0) {
            return matches;
        } else {
            return null;
        }
    }

    protected Map<Object, Object> queryLesserEqual(Number value) {
        Map<Object, Object> matches = new HashMap<>();
        for (Object key : this.tokenIndex.keySet()) {
            if (key instanceof Number v) {
                if (Evaluate.evaluateLessEqual(v, value)) {
                    @SuppressWarnings("unchecked")
                    Map<Object, Object> data = (Map<Object, Object>) tokenIndex.get(key);
                    matches.putAll(data);
                }
            }
        }
        if (matches.size() > 0) {
            return matches;
        } else {
            return null;
        }
    }

    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        buf.append("dimension " + this.name + " ?" + this.variableName);
        buf.append(" : autoIndex(" + this.autoIndex + ")");
        if (tokenIndex != null) {
            buf.append(" : index size(" + tokenIndex.size() + ")");
        } else {
            buf.append(" : index size(0)");
        }
        if (binding != null && binding.leftrow > -1) {
            buf.append(" : row(" + binding.leftrow + "), col(" + binding.leftIndex + ")");
        }
        return buf.toString();
    }
}
