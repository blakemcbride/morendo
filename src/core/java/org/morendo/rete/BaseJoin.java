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
import org.morendo.rete.util.NodeUtils;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * @author Peter Lin
 *     <p>BaseJoin is the abstract base for all join node classes.
 */
public abstract class BaseJoin extends BaseNode {

    /** */
    /** binding for the join */
    protected Binding[] binds = null;

    private Binding[] equalities = null;

    /**
     * @param id
     */
    public BaseJoin(int id) {
        super(id);
    }

    /**
     * Subclasses must implement this method. assertLeft takes inputs from left input adapter nodes
     * and join nodes.
     *
     * @param lfacts
     * @param engine
     */
    public abstract void assertLeft(Index lfacts, Rete engine, WorkingMemory mem)
            throws AssertException;

    /**
     * Subclasses must implement this method. assertRight takes input from alpha nodes.
     *
     * @param rfact
     * @param engine
     */
    public abstract void assertRight(Fact rfact, Rete engine, WorkingMemory mem)
            throws AssertException;

    /**
     * Subclasses must implement this method. retractLeft takes input from left input adapter nodes
     * and join nodes.
     *
     * @param lfacts
     * @param engine
     */
    public abstract void retractLeft(Index lfacts, Rete engine, WorkingMemory mem)
            throws RetractException;

    /**
     * Subclasses must implement this method. retractRight takes input from alpha nodes.
     *
     * @param rfact
     * @param engine
     */
    public abstract void retractRight(Fact rfact, Rete engine, WorkingMemory mem)
            throws RetractException;

    /**
     * Set the bindings for this join
     *
     * @param binds
     */
    public void setBindings(Binding[] binds) {
        this.binds = binds;
        this.equalities = null;
    }

    /** The bindings a {@link JoinMemory} is hashed by: a slot equal to a variable. */
    private Binding[] equalities() {
        if (this.equalities == null) {
            List<Binding> found = new ArrayList<>();
            for (Binding bind : this.binds) {
                // a Binding2 is a call or a comparison
                if (!(bind instanceof Binding2) && !bind.negated()) {
                    found.add(bind);
                }
            }
            this.equalities = found.toArray(new Binding[0]);
        }
        return this.equalities;
    }

    /** The values a left tuple is found by in a {@link JoinMemory}. */
    EqHashIndex leftKey(Index tuple) {
        return new EqHashIndex(NodeUtils.getLeftValues(equalities(), tuple.getFacts()));
    }

    /** The values a right fact is found by in a {@link JoinMemory}. */
    EqHashIndex rightKey(Fact fact) {
        return new EqHashIndex(NodeUtils.getRightValues(equalities(), fact));
    }

    public void addSuccessorNode(BaseNode node, Rete engine, WorkingMemory mem)
            throws AssertException {
        if (node instanceof BaseJoin baseJoin) {
            addSuccessorNode(baseJoin, engine, mem);
        } else {
            addSuccessorNode((TerminalNode) node, engine, mem);
        }
    }

    /** The key under which a first join keeps the one tuple it propagated. */
    private static final String PROPAGATED = "propagated";

    /**
     * For the first joins of exists, only and multiple, which pass on a single tuple of their own:
     * propagates it and remembers it, so that the retract later takes back the same tuple.
     */
    protected void propagateTuple(Index inx, Rete engine, WorkingMemory mem)
            throws AssertException {
        mem.<Map<Object, Object>>getBetaLeftMemory(this).put(PROPAGATED, inx);
        propagateAssert(inx, engine, mem);
    }

    /** Retracts the tuple {@link #propagateTuple} passed on, if there is one. */
    protected void retractTuple(Rete engine, WorkingMemory mem) throws RetractException {
        Object inx = mem.<Map<Object, Object>>getBetaLeftMemory(this).remove(PROPAGATED);
        if (inx instanceof Index tuple) {
            propagateRetract(tuple, engine, mem);
        }
    }

    /** Whether {@link #propagateTuple} passed on a tuple that is still standing. */
    protected boolean hasTuple(WorkingMemory mem) {
        return mem.<Map<Object, Object>>getBetaLeftMemory(this).containsKey(PROPAGATED);
    }

    /**
     * When new Successor nodes are added, we propogate the facts that matched to the new join node.
     *
     * @param node
     * @param engine
     * @param mem
     * @throws AssertException
     */
    public void addSuccessorNode(BaseJoin node, Rete engine, WorkingMemory mem)
            throws AssertException {
        if (addNode(node)) {
            // first, we get the memory for this node
            Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
            // replay every existing match into the new join
            for (Object omem : leftmem.values()) {
                if (!(omem instanceof BetaMemory bmem)) {
                    continue;
                }
                Index left = bmem.getIndex();
                // replay the right facts this tuple matched
                Iterator<?> ritr = bmem.iterateRightFacts();
                while (ritr != null && ritr.hasNext()) {
                    Fact rfcts = (Fact) ritr.next();
                    // now assert in the new join node
                    node.assertLeft(left.add(rfcts), engine, mem);
                }
            }
        }
    }

    /**
     * it's unlikely 2 rules are identical, except for the name. The implementation gets the current
     * memory and propogates, but I wonder how much sense this makes in a real production
     * environment. An user really shouldn't be deploying identical rules with different rule name.
     *
     * @param node
     * @param engine
     * @param mem
     * @throws AssertException
     */
    public void addSuccessorNode(TerminalNode node, Rete engine, WorkingMemory mem)
            throws AssertException {
        if (addNode(node)) {
            // first, we get the memory for this node
            Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
            // now we iterate over the entry set
            for (Object omem : leftmem.values()) {
                if (omem instanceof BetaMemory bmem) {
                    Index left = bmem.getIndex();
                    // replay the right facts this tuple matched
                    Iterator<?> ritr = bmem.iterateRightFacts();
                    while (ritr != null && ritr.hasNext()) {
                        Fact rfcts = (Fact) ritr.next();
                        // merge the left and right fact into a new Array
                        node.assertFacts(left.add(rfcts), engine, mem);
                    }
                }
            }
        }
    }

    /**
     * Method is used to decompose the network and make sure the nodes are detached from each other.
     */
    public void removeAllSuccessors() {
        for (int idx = 0; idx < this.successorNodes.length; idx++) {
            BaseNode bn = this.successorNodes[idx];
            bn.removeAllSuccessors();
        }
        this.successorNodes = new BaseNode[0];
        this.useCount = 0;
    }

    /**
     * Method is used to pass a fact to the successor nodes
     *
     * @param fact
     * @param engine
     */
    protected void propagateAssert(Index inx, Rete engine, WorkingMemory mem)
            throws AssertException {
        for (int idx = 0; idx < this.successorNodes.length; idx++) {
            BaseNode node = this.successorNodes[idx];
            if (node instanceof BaseJoin baseJoinValue) {
                (baseJoinValue).assertLeft(inx, engine, mem);
            } else if (node instanceof TerminalNode terminalNode) {
                (terminalNode).assertFacts(inx, engine, mem);
            }
        }
    }

    /**
     * method for propogating the retract
     *
     * @param fact
     * @param engine
     */
    protected void propagateRetract(Index inx, Rete engine, WorkingMemory mem)
            throws RetractException {
        for (int idx = 0; idx < this.successorNodes.length; idx++) {
            BaseNode node = this.successorNodes[idx];
            if (node instanceof BaseJoin) {
                ((BaseJoin) node).retractLeft(inx, engine, mem);
            } else if (node instanceof TerminalNode terminalNodeValue) {
                (terminalNodeValue).retractFacts(inx, engine, mem);
            }
        }
    }
}
