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
import org.morendo.rete.query.QueryRootNode;

import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;

/**
 * @author Peter Lin
 *     <p>RootNode does not extend BaseNode like all other RETE nodes. This is done for a couple of
 *     reasons.<br>
 *     <ul>
 *       <li>RootNode doesn't need to have a memory
 *       <li>RootNode only has ObjectTypeNode for successors
 *       <li>RootNode doesn't need the toPPString and other string methods
 *     </ul>
 *     In the future, the design may change. For now, I've decided to keep it as simple as
 *     necessary.
 */
public class RootNode {

    /** */
    protected Map<Template, ObjectTypeNode> inputNodes = null;

    /** */
    public RootNode(Rete engine) {
        super();
        inputNodes = engine.newMap();
    }

    /**
     * Add a new ObjectTypeNode. The implementation will check to see if the node already exists. It
     * will only add the node if it doesn't already exist in the network.
     *
     * @param node
     */
    public void addObjectTypeNode(ObjectTypeNode node) {
        if (!this.inputNodes.containsKey(node.getDeftemplate())) {
            this.inputNodes.put(node.getDeftemplate(), node);
        }
    }

    /**
     * The current implementation just removes the ObjectTypeNode and doesn't prevent the removal.
     * The method should be called with care, since removing the ObjectTypeNode can have serious
     * negative effects. This would generally occur when an undeftemplate occurs.
     */
    public void removeObjectTypeNode(ObjectTypeNode node) {
        this.inputNodes.remove(node.getDeftemplate());
    }

    /**
     * Return the HashMap with all the ObjectTypeNodes
     *
     * @return
     */
    public Map<?, ?> getObjectTypeNodes() {
        return this.inputNodes;
    }

    /**
     * assertObject begins the pattern matching
     *
     * @param fact
     * @param engine
     * @param mem
     * @throws AssertException
     */
    public synchronized void assertObject(Fact fact, Rete engine, WorkingMemory mem)
            throws AssertException {
        // a new change: the activations this fact makes are the most recent, and the fact (new
        // or modified) is the most recent fact
        fact.setRecency(engine.tick());
        // we assume Rete has already checked to see if the object
        // has been added to the working memory, so we just assert.
        // we need to lookup the defclass and deftemplate to assert
        // the object to the network
        this.propagating++;
        try {
            ObjectTypeNode otn = this.inputNodes.get(fact.getDeftemplate());
            if (otn != null) {
                otn.assertFact(fact, engine, mem);
            }
            if (fact.getDeftemplate().getParent() != null) {
                assertObjectParent(fact, fact.getDeftemplate().getParent(), engine, mem);
            }
        } finally {
            try {
                settle(engine, mem);
            } catch (RetractException e) {
                throw new AssertException(e.getMessage());
            }
        }
    }

    /** How many facts are on their way through the network (a condition's call may assert one). */
    private int propagating = 0;

    /**
     * The tuples whose count of inner tuples the fact on its way has changed, by node. A node's
     * number is higher than those of the nodes it gets its tuples from.
     */
    private final NavigableMap<TupleNotJoin, Set<Index>> unsettled =
            new TreeMap<>(Comparator.comparingInt(TupleNotJoin::getNodeId));

    /**
     * Has the node look at the tuple again when the fact has been everywhere; false when no fact is
     * on its way, as while a rule is defined, and the node is to do so now.
     */
    boolean settleLater(TupleNotJoin node, Index tuple) {
        if (this.propagating == 0) {
            return false;
        }
        this.unsettled.computeIfAbsent(node, n -> new LinkedHashSet<>()).add(tuple);
        return true;
    }

    private void settle(Rete engine, WorkingMemory mem) throws AssertException, RetractException {
        try {
            // a node passing a tuple on may unsettle those after it
            while (this.propagating == 1 && !this.unsettled.isEmpty()) {
                Map.Entry<TupleNotJoin, Set<Index>> next = this.unsettled.pollFirstEntry();
                for (Index tuple : next.getValue()) {
                    next.getKey().settle(tuple, engine, mem);
                }
            }
        } finally {
            this.propagating--;
        }
    }

    /**
     * Method will get the deftemplate's parent and do a lookup
     *
     * @param fact
     * @param templates
     * @throws AssertException
     */
    public synchronized void assertObjectParent(
            Fact fact, Template template, Rete engine, WorkingMemory mem) throws AssertException {
        ObjectTypeNode otn = this.inputNodes.get(template);
        if (otn != null) {
            otn.assertFact(fact, engine, mem);
        }
        if (template.getParent() != null) {
            assertObjectParent(fact, template.getParent(), engine, mem);
        }
    }

    /**
     * Retract an object from the Working memory
     *
     * @param objInstance
     */
    public synchronized void retractObject(Fact fact, Rete engine, WorkingMemory mem)
            throws RetractException {
        engine.tick();
        this.propagating++;
        try {
            ObjectTypeNode otn = this.inputNodes.get(fact.getDeftemplate());
            if (otn != null) {
                otn.retractFact(fact, engine, mem);
            }
            if (fact.getDeftemplate().getParent() != null) {
                retractObjectParent(fact, fact.getDeftemplate().getParent(), engine, mem);
            }
        } finally {
            try {
                settle(engine, mem);
            } catch (AssertException e) {
                throw new RetractException(e.getMessage());
            }
        }
    }

    /**
     * Method will get the deftemplate's parent and do a lookup
     *
     * @param fact
     * @param templates
     * @throws AssertException
     */
    public synchronized void retractObjectParent(
            Fact fact, Template template, Rete engine, WorkingMemory mem) throws RetractException {
        ObjectTypeNode otn = this.inputNodes.get(template);
        if (otn != null) {
            otn.retractFact(fact, engine, mem);
        }
        if (template.getParent() != null) {
            retractObjectParent(fact, template.getParent(), engine, mem);
        }
    }

    public synchronized void clear() {
        Iterator<?> itr = this.inputNodes.values().iterator();
        while (itr.hasNext()) {
            ObjectTypeNode otn = (ObjectTypeNode) itr.next();
            otn.clearSuccessors();
        }
        this.inputNodes.clear();
    }

    /**
     * Method will create QueryRootNode and add a clone of each ObjectTypeNode. We do this so the
     * query network is completely separate from the RETE network.
     *
     * @param engine
     * @return
     */
    public QueryRootNode createQueryRoot(Rete engine) {
        QueryRootNode queryRoot = new QueryRootNode(engine, this);
        Iterator<?> iterator = this.inputNodes.values().iterator();
        while (iterator.hasNext()) {
            ObjectTypeNode otn = (ObjectTypeNode) iterator.next();
            queryRoot.addQueryObjTypeNode(otn.createQueryObjTypeNode(engine));
        }
        return queryRoot;
    }
}
