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

import java.util.Iterator;
import java.util.Map;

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
        ObjectTypeNode otn = this.inputNodes.get(fact.getDeftemplate());
        if (otn != null) {
            otn.assertFact(fact, engine, mem);
        }
        if (fact.getDeftemplate().getParent() != null) {
            assertObjectParent(fact, fact.getDeftemplate().getParent(), engine, mem);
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
        this.retracting.add(fact);
        try {
            ObjectTypeNode otn = this.inputNodes.get(fact.getDeftemplate());
            if (otn != null) {
                otn.retractFact(fact, engine, mem);
            }
            if (fact.getDeftemplate().getParent() != null) {
                retractObjectParent(fact, fact.getDeftemplate().getParent(), engine, mem);
            }
        } finally {
            this.retracting.remove(fact);
        }
    }

    /** The facts whose retraction is propagating through the network. */
    private final java.util.Set<Fact> retracting =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    /** Whether the fact is being retracted right now (its retracts are still on their way). */
    public boolean isRetracting(Fact fact) {
        return this.retracting.contains(fact.base());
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
