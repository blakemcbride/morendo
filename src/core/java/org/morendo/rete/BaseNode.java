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

import java.util.Map;

/**
 * @author Peter Lin
 *     <p>BaseNode is meant to define common logic that all nodes must have and implement common
 *     logic.
 */
public abstract class BaseNode implements Print {

    /** */
    protected int nodeID;

    /** We use an object Array to keep things efficient */
    protected BaseNode[] successorNodes = new BaseNode[0];

    /**
     * The useCount is used to keep track of how many times an Alpha node is shared. This is needed
     * so that we can dynamically remove a rule at run time and remove the node from the network. If
     * we didn't keep count, it would be harder to figure out if we can remove the node.
     */
    protected int useCount = 0;

    protected boolean watch = false;

    /**
     * BaseNode has only one constructor which takes an unique node id. All subclasses need to call
     * the constructor.
     */
    public BaseNode(int id) {
        super();
        this.nodeID = id;
    }

    public void setWatch(boolean watch) {
        this.watch = watch;
    }

    public boolean isWatch() {
        return this.watch;
    }

    /**
     * return the times the node is shared
     *
     * @return
     */
    public int getUseCount() {
        return this.useCount;
    }

    /** Returns the successor nodes */
    public Object[] getSuccessorNodes() {
        return successorNodes;
    }

    protected boolean containsNode(Object[] list, Object node) {
        boolean cn = false;
        for (int idx = 0; idx < list.length; idx++) {
            if (list[idx] == node) {
                cn = true;
                break;
            }
        }
        return cn;
    }

    /**
     * Add the node to the list of successors
     *
     * @param n
     * @return
     */
    protected boolean addNode(BaseNode n) {
        boolean add = false;
        if (!containsNode(this.successorNodes, n)) {
            this.successorNodes = ConversionUtils.add(this.successorNodes, n);
            add = true;
        }
        return add;
    }

    /**
     * remove the node from the succesors
     *
     * @param n
     * @return
     */
    public boolean removeNode(BaseNode n) {
        boolean rem = false;
        if (containsNode(this.successorNodes, n)) {
            this.successorNodes = ConversionUtils.remove(this.successorNodes, n);
            rem = true;
        }
        return rem;
    }

    public abstract void addSuccessorNode(BaseNode node, Rete engine, WorkingMemory mem)
            throws AssertException;

    /**
     * Method is used to decompose the network and make sure the nodes are detached from each other
     */
    public abstract void removeAllSuccessors();

    /** Subclasses need to implement clear and make sure all memories are cleared properly. */
    public void clear(WorkingMemory mem) {
        Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
        leftmem.clear();
        HashedAlphaMemoryImpl rightmem = mem.getBetaRightMemory(this);
        rightmem.clear();
    }

    /**
     * Return the node id
     *
     * @return
     */
    public int getNodeId() {
        return this.nodeID;
    }

    /**
     * every time the node is shared, the method needs to be called so we keep an accurate count.
     */
    public void incrementUseCount() {
        this.useCount++;
    }

    /**
     * every time a rule is removed from the network we need to decrement the count. Once the count
     * reaches zero, we can remove the node by calling it's finalize.
     */
    public void decrementUseCount() {
        this.useCount--;
    }

    /** toString should return a string format of the node and the pattern it matches. */
    public abstract String toString();

    /**
     * hashString should return a string which can be used as a key for HashMap or HashTable
     *
     * @return
     */
    public String hashString() {
        return "";
    }

    /**
     * A literal's text in a node's identity: text (a string or a symbol, which patterns match
     * alike) in quotes, so that the number 1 and the string "1", which never match each other, do
     * not share a node.
     */
    public static String valueKey(Object value) {
        if (value instanceof CharSequence text) {
            return "\"" + text + "\"";
        }
        if (value instanceof Object[] list) {
            StringBuilder buf = new StringBuilder("(");
            for (Object item : list) {
                buf.append(valueKey(item)).append(' ');
            }
            return buf.append(')').toString();
        }
        return String.valueOf(value);
    }

    /**
     * toPPString should return a string format, but formatted nicely so it's easier for humans to
     * read. Chances are this method will be used in debugging mode, so the more descriptive the
     * string is, the easier it is to figure out what the node does.
     *
     * @return
     */
    public abstract String toPPString();
}
