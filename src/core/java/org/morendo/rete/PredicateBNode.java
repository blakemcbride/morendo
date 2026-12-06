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

import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.RetractException;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * @author Peter Lin
 *     <p>HashedBetaNode indexes the right input to improve cross product performance.
 */
public class PredicateBNode extends BaseJoin {

    /** */
    public PredicateBNode(int id) {
        super(id);
    }

    /**
     * Set the bindings for this join
     *
     * @param binds
     */
    public void setBindings(Binding[] binds) {
        this.binds = binds;
    }

    /** clear will clear the lists */
    public void clear(WorkingMemory mem) {
        Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
        Map<?, ?> rightmem = mem.getBetaRightMemory(this);
        Iterator<?> itr = leftmem.keySet().iterator();
        // first we iterate over the list for each fact
        // and clear it.
        while (itr.hasNext()) {
            BetaMemory bmem = (BetaMemory) leftmem.get(itr.next());
            bmem.clear();
        }
        // now that we've cleared the list for each fact, we
        // can clear the Map.
        leftmem.clear();
        rightmem.clear();
    }

    /**
     * assertLeft takes an array of facts. Since the next join may be joining against one or more
     * objects, we need to pass all previously matched facts.
     *
     * @param factInstance
     * @param engine
     */
    public void assertLeft(Index linx, Rete engine, WorkingMemory mem) throws AssertException {
        Map<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
        BetaMemory bmem = new BetaMemoryImpl(linx, engine);
        leftmem.put(linx, bmem);
        // the facts with the values the join compares for equality; each of them is evaluated
        JoinMemory<Fact, Fact> rightmem = mem.getBetaRightMemory(this);
        for (Fact rfact : rightmem.matching(leftKey(linx))) {
            if (evaluate(linx.getFacts(), rfact, engine)) {
                bmem.addMatch(rfact);
                this.propagateAssert(linx.add(rfact), engine, mem);
            }
        }
    }

    /**
     * Assert from the right side is always going to be from an Alpha node.
     *
     * @param factInstance
     * @param engine
     */
    public void assertRight(Fact rfact, Rete engine, WorkingMemory mem) throws AssertException {
        JoinMemory<Fact, Fact> rightmem = mem.getBetaRightMemory(this);
        rightmem.put(rfact, rfact);
        JoinMemory<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
        for (BetaMemory bmem : leftmem.matching(rightmem.indexOf(rfact))) {
            if (this.evaluate(bmem.getLeftFacts(), rfact, engine)) {
                // now we propogate
                bmem.addMatch(rfact);
                this.propagateAssert(bmem.getIndex().add(rfact), engine, mem);
            }
        }
    }

    /**
     * Retracting from the left requires that we propogate the
     *
     * @param factInstance
     * @param engine
     */
    public void retractLeft(Index linx, Rete engine, WorkingMemory mem) throws RetractException {
        Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
        // the combinations passed on are the ones the tuple's memory recorded (every right fact
        // was retracted with it, matched or not)
        BetaMemory bmem = (BetaMemory) leftmem.remove(linx);
        if (bmem == null) {
            return;
        }
        List<Fact> matched = new ArrayList<>();
        for (Iterator<?> itr = bmem.iterateRightFacts(); itr.hasNext(); ) {
            matched.add((Fact) itr.next());
        }
        for (Fact rfact : matched) {
            propagateRetract(linx.add(rfact), engine, mem);
        }
    }

    /**
     * Retract from the right works in the following order. 1. remove the fact from the right memory
     * 2. check which left memory matched 3. propogate the retract
     *
     * @param factInstance
     * @param engine
     */
    public void retractRight(Fact rfact, Rete engine, WorkingMemory mem) throws RetractException {
        JoinMemory<Fact, Fact> rightmem = mem.getBetaRightMemory(this);
        // the values it came with: an object's may have changed since
        EqHashIndex values = rightmem.indexOf(rfact);
        if (values == null) {
            return;
        }
        rightmem.remove(rfact);
        JoinMemory<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
        for (BetaMemory bmem : leftmem.matching(values)) {
            // what matched when the fact came, not the predicate now: a global or a side
            // effect may have changed its answer, and the match passed on stayed
            if (bmem.matched(rfact)) {
                bmem.removeMatch(rfact);
                propagateRetract(bmem.getIndex().add(rfact), engine, mem);
            }
        }
    }

    /**
     * Method will use the right binding to perform the evaluation of the join. Since we are
     * building joins similar to how CLIPS and other rule engines handle it, it means 95% of the
     * time the right fact list only has 1 fact.
     *
     * @param leftlist
     * @param right
     * @return
     */
    public boolean evaluate(Fact[] leftlist, Fact right, Rete engine) {
        boolean eval = true;
        // we iterate over the binds and evaluate the facts
        for (int idx = 0; idx < this.binds.length; idx++) {
            Binding bnd = binds[idx];
            if (bnd instanceof Binding2 binding2) {
                eval = binding2.matches(leftlist, right, engine, false);
            } else {
                eval = bnd.evaluate(leftlist, right);
            }
            if (!eval) {
                break;
            }
        }
        return eval;
    }

    /** Basic implementation will return string format of the betaNode */
    public String toString() {
        StringBuilder buf = new StringBuilder();
        for (int idx = 0; idx < this.binds.length; idx++) {
            if (idx > 0) {
                buf.append(" && ");
            }
            buf.append(this.binds[idx].toBindString());
        }
        return buf.toString();
    }

    /** returns the node named + node id and the bindings in a string format */
    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        buf.append("PredicateBNode-" + this.nodeID + "> ");
        for (int idx = 0; idx < this.binds.length; idx++) {
            if (idx > 0) {
                buf.append(" && ");
            }
            if (this.binds[idx] != null) {
                buf.append(this.binds[idx].toPPString());
            }
        }
        return buf.toString();
    }
}
