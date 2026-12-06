/*
 * Copyright 2002-2008 Peter Lin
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

import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.RetractException;

/**
 * @author Peter Lin
 *     <p>AbstractTemporalNode is the base class for all temporal joins. For performance reasons, we
 *     will have several subclasses.
 */
public abstract class AbstractTemporalNode extends BaseJoin {

    /** */
    /**
     * The relative elapsed time for the left side of the join. The default value is 0 to indicate
     * it has no time window
     */
    protected long leftElapsedTime = 0;

    /**
     * the relative elapsed time for the right side of the join The default value is 0 to indicate
     * it has no time window
     */
    protected long rightElapsedTime = 0;

    public AbstractTemporalNode(int id) {
        super(id);
    }

    /**
     * assertLeft takes an array of facts. Since the next join may be joining against one or more
     * objects, we need to pass all previously matched facts.
     *
     * @param factInstance
     * @param engine
     */
    public abstract void assertLeft(Index linx, Rete engine, WorkingMemory mem)
            throws AssertException;

    /**
     * Assert from the right side is always going to be from an Alpha node.
     *
     * @param factInstance
     * @param engine
     */
    public abstract void assertRight(Fact rfact, Rete engine, WorkingMemory mem)
            throws AssertException;

    /**
     * Retracting from the left requires that we propogate the
     *
     * @param factInstance
     * @param engine
     */
    public abstract void retractLeft(Index linx, Rete engine, WorkingMemory mem)
            throws RetractException;

    /**
     * Retract from the right works in the following order. 1. remove the fact from the right memory
     * 2. check which left memory matched 3. propogate the retract
     *
     * @param factInstance
     * @param engine
     */
    public abstract void retractRight(Fact rfact, Rete engine, WorkingMemory mem)
            throws RetractException;

    /**
     * evaluate will first compare the timestamp of the last fact in the fact array of the left and
     * make sure the fact is still fresh. if it is not fresh, the method returns false.
     *
     * @param leftlist
     * @param right
     * @return
     */
    public boolean evaluate(Fact[] leftlist, Fact right, long time) {
        boolean eval = true;
        // first we compare the timestamp of the last fact in the
        // fact array. the last fact should be the fact with a
        // relative time window
        if (leftlist[leftlist.length - 1].timeStamp() > time) {
            // we iterate over the binds and evaluate the facts
            for (int idx = 0; idx < this.binds.length; idx++) {
                // we got the binding
                Binding bnd = binds[idx];
                eval = bnd.evaluate(leftlist, right);
                if (!eval) {
                    break;
                }
            }
            return eval;
        } else {
            return false;
        }
    }

    /**
     * The bindings the memories hash on: the plain equalities. Not-equal and predicate bindings
     * cannot be hashed; {@link #matches} tests them.
     */
    protected Binding[] hashBinds() {
        return java.util.Arrays.stream(this.binds)
                .filter(
                        b ->
                                !b.negated()
                                        && !b.isPredJoin()
                                        && !(b instanceof Binding2 b2 && b2.getFunction() != null))
                .toArray(Binding[]::new);
    }

    /** Whether the right fact matches the tuple on every binding, predicates included. */
    protected boolean matches(Fact[] left, Fact right, Rete engine) {
        for (Binding bnd : this.binds) {
            boolean ok =
                    bnd instanceof Binding2 b2
                            ? b2.matches(left, right, engine, false)
                            : bnd.evaluate(left, right);
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    /** Whether the tuple's last fact is still inside its time window. */
    protected static boolean fresh(Fact[] left, long time) {
        return left[left.length - 1].timeStamp() > time;
    }

    /** {@link #evaluate(Fact[], Fact, long)} with predicate bindings evaluated as well. */
    public boolean evaluate(Fact[] leftlist, Fact right, long time, Rete engine) {
        return fresh(leftlist, time) && matches(leftlist, right, engine);
    }

    protected long getRightTime() {
        long time;
        long ts = System.currentTimeMillis();
        if (this.rightElapsedTime > 0) {
            time = ts - this.rightElapsedTime;
        } else {
            // no window on this side: every fact is fresh enough
            time = Long.MIN_VALUE;
        }
        return time;
    }

    protected long getLeftTime() {
        long time;
        if (this.leftElapsedTime > 0) {
            time = System.currentTimeMillis() - this.leftElapsedTime;
        } else {
            // no window on this side: every fact is fresh enough
            time = Long.MIN_VALUE;
        }
        return time;
    }

    /** Basic implementation will return string format of the betaNode */
    public abstract String toString();

    /** returns the node named + node id and the bindings in a string format */
    public abstract String toPPString();

    public long getLeftElapsedTime() {
        return leftElapsedTime;
    }

    public void setLeftElapsedTime(long leftElapsedTime) {
        this.leftElapsedTime = leftElapsedTime;
    }

    public long getRightElapsedTime() {
        return rightElapsedTime;
    }

    public void setRightElapsedTime(long rightElapsedTime) {
        this.rightElapsedTime = rightElapsedTime;
    }
}
