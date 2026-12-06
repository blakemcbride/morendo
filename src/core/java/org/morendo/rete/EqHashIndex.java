/*
 * Copyright 2002-2008 Peter Lin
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

/**
 * @author Peter Lin
 *     <p>EqHashIndex is used by the BetaNode for indexing the facts that enter from the right.
 */
public class EqHashIndex implements HashIndex {

    /** */
    private Object[] values = null;

    /** The values as compared ({@link Evaluate#key}): 1 and 1.0, nil and null are one key. */
    private Object[] keys = null;

    private int hashCode;

    /** */
    public EqHashIndex(Object[] thevalues) {
        super();
        this.values = thevalues;
        if (thevalues != null) {
            this.keys = new Object[thevalues.length];
            for (int idx = 0; idx < thevalues.length; idx++) {
                this.keys[idx] = Evaluate.key(thevalues[idx]);
            }
        }
        calculateHash();
    }

    /** This is a very simple implementation that gets the slot hash from the deffact. */
    private void calculateHash() {
        if (this.keys != null) {
            for (int idx = 0; idx < keys.length; idx++) {
                this.hashCode += keys[idx].hashCode();
            }
        }
    }

    /** Whether it holds no values: the index of a join that compares none for equality. */
    boolean isEmpty() {
        return this.keys == null || this.keys.length == 0;
    }

    public void clear() {
        this.values = null;
        this.keys = null;
    }

    /** The method returns true if all values are equal */
    public boolean equals(Object val) {
        if (this == val) {
            return true;
        }
        if (!(val instanceof EqHashIndex eval)) {
            return false;
        }
        boolean eq = true;
        for (int idx = 0; idx < keys.length; idx++) {
            if (!eval.keys[idx].equals(this.keys[idx])) {
                eq = false;
                break;
            }
        }
        return eq;
    }

    /**
     * Returns true if all values are not equal, by the rules of Evaluate.evaluateNotEqual (so "nil"
     * differs from any value except nil, and numbers compare numerically), with this index as the
     * left side and the given one as the right side, as in Binding.evaluate.
     *
     * @param val
     * @return
     */
    public boolean notEquals(Object val) {
        if (this == val) {
            return false;
        }
        EqHashIndex eval = (EqHashIndex) val;
        for (int idx = 0; idx < values.length; idx++) {
            if (!Evaluate.evaluateNotEqual(this.values[idx], eval.values[idx])) {
                return false;
            }
        }
        return true;
    }

    /** Method simply returns the cached hashCode. */
    public int hashCode() {
        return this.hashCode;
    }

    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            buf.append(String.valueOf(values[i]));
        }
        return buf.toString();
    }
}
