/*
 * Copyright 2002-2010 Peter Lin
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
import org.morendo.rete.util.NodeUtils;

import java.util.Iterator;
import java.util.Map;

/**
 * @author Peter Lin
 *     <p>HashedNotEqBNode2 indexes the right input for joins that use not equal to. It uses 2
 *     levels of indexing. The first is the bindings for equal to, the second is not equal to.
 */
public class HashedNotEqNJoin extends BaseJoin {

    /** */
    public HashedNotEqNJoin(int id) {
        super(id);
    }

    /** clear will clear the lists */
    public void clear(WorkingMemory mem) {
        Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
        HashedNeqAlphaMemory rightmem = mem.getBetaRightMemory(this);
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
        Map<Index, Index> leftmem = mem.getBetaLeftMemory(this);

        leftmem.put(linx, linx);
        // need to think the getLeftValues through better to
        // account for cases when a join has no bindings
        NotEqHashIndex inx =
                new NotEqHashIndex(NodeUtils.getLeftBindValues(this.binds, linx.getFacts()));
        HashedNeqAlphaMemory rightmem = mem.getBetaRightMemory(this);
        if (rightmem.zeroMatch(inx)) {
            this.propagateAssert(linx, engine, mem);
        }
    }

    /**
     * Assert from the right side is always going to be from an Alpha node.
     *
     * @param factInstance
     * @param engine
     */
    public void assertRight(Fact rfact, Rete engine, WorkingMemory mem) throws AssertException {
        // get the memory for the node
        HashedNeqAlphaMemory rightmem = mem.getBetaRightMemory(this);
        NotEqHashIndex inx = new NotEqHashIndex(NodeUtils.getRightBindValues(this.binds, rfact));

        Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
        Iterator<?> itr = leftmem.values().iterator();
        while (itr.hasNext()) {
            Index linx = (Index) itr.next();
            if (this.evaluate(linx.getFacts(), rfact)) {
                // rfact matches this left tuple, which was propagated only while
                // it had no match: retract it when rfact is its first one, i.e.
                // when the tuple's own bind values had no match before rfact
                // was added (rfact's bind values say nothing about that).
                if (rightmem.zeroMatch(leftIndex(linx))) {
                    try {
                        this.propagateRetract(linx, engine, mem);
                    } catch (RetractException e) {
                        throw new AssertException("NotJion - " + e.getMessage());
                    }
                }
            }
        }
        rightmem.addPartialMatch(inx, rfact, engine);
    }

    /**
     * Retracting from the left requires that we propogate the
     *
     * @param factInstance
     * @param engine
     */
    public void retractLeft(Index linx, Rete engine, WorkingMemory mem) throws RetractException {
        Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
        leftmem.remove(linx);
        propagateRetract(linx, engine, mem);
    }

    /**
     * Retract from the right works in the following order. 1. remove the fact from the right memory
     * 2. check which left memory matched 3. propogate the retract
     *
     * @param factInstance
     * @param engine
     */
    public void retractRight(Fact rfact, Rete engine, WorkingMemory mem) throws RetractException {
        NotEqHashIndex inx = new NotEqHashIndex(NodeUtils.getRightBindValues(this.binds, rfact));
        HashedNeqAlphaMemory rightmem = mem.getBetaRightMemory(this);
        if (!rightmem.isPartialMatch(inx, rfact)) {
            // a fact this join never saw blocked nothing
            return;
        }
        // first we remove the fact from the right
        rightmem.removePartialMatch(inx, rfact);
        // a left tuple that rfact matched is propagated when rfact was its last
        // match; facts in other sub-buckets may still match it
        Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
        Iterator<?> itr = leftmem.values().iterator();
        while (itr.hasNext()) {
            Index linx = (Index) itr.next();
            if (this.evaluate(linx.getFacts(), rfact)) {
                if (rightmem.zeroMatch(leftIndex(linx))) {
                    try {
                        propagateAssert(linx, engine, mem);
                    } catch (AssertException e) {
                        throw new RetractException("NotJion - " + e.getMessage());
                    }
                }
            }
        }
    }

    /** The index of a left tuple's bind values, for looking up its matches in the right memory. */
    private NotEqHashIndex leftIndex(Index linx) {
        return new NotEqHashIndex(NodeUtils.getLeftBindValues(this.binds, linx.getFacts()));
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
    public boolean evaluate(Fact[] leftlist, Fact right) {
        boolean eval = true;
        // we iterate over the binds and evaluate the facts
        for (int idx = 0; idx < this.binds.length; idx++) {
            Binding bnd = binds[idx];
            eval = bnd.evaluate(leftlist, right);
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

    /** returs the node name + id and bindings */
    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        buf.append("HashedNotEqNJoin-" + this.nodeID + "> ");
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
