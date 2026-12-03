/*
 * Copyright 2026 Blake McBride
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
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

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * A not-join whose right input is a stream of tuples rather than facts: the output of a sub-network
 * that starts from this node's own left input. A left tuple passes while no right tuple begins with
 * it. This is what {@code forall} compiles to: {@code (forall A B)} is "no A without B", a
 * TupleNotJoin whose right side is the tuples (left, A) that found no B. {@code (not (and A B))} is
 * one TupleNotJoin whose right side is the tuples (left, A, B).
 */
public class TupleNotJoin extends BaseJoin {

    /** The number of facts in a left tuple; right tuples repeat them as a prefix. */
    private final int prefixWidth;

    /** What the node was compiled from, for printing: forall or not/and. */
    private final String label;

    public TupleNotJoin(int id, int prefixWidth) {
        this(id, prefixWidth, "forall");
    }

    public TupleNotJoin(int id, int prefixWidth, String label) {
        super(id);
        this.prefixWidth = prefixWidth;
        this.label = label;
    }

    public String getLabel() {
        return this.label;
    }

    private Index prefix(Index right) {
        Fact[] facts = right.getFacts();
        return facts.length == this.prefixWidth
                ? right
                : new Index(Arrays.copyOf(facts, this.prefixWidth));
    }

    /**
     * The right memory maps an outer tuple (the prefix) to the set of complete inner tuples that
     * block it; a set rather than a count, so that a retract of a tuple this node never saw (an
     * upstream join passing it on) changes nothing. The left memory keeps, for every entering
     * tuple, the number of its blockers.
     */
    private static Set<Index> blockers(Map<Index, Set<Index>> rightmem, Index key) {
        Set<Index> set = rightmem.get(key);
        return set == null ? Set.of() : set;
    }

    public void assertLeft(Index linx, Rete engine, WorkingMemory mem) throws AssertException {
        Map<Index, int[]> leftmem = mem.getBetaLeftMemory(this);
        Map<Index, Set<Index>> rightmem = mem.getBetaRightMemory(this);
        int[] count = new int[] {blockers(rightmem, linx).size()};
        leftmem.put(linx, count);
        if (count[0] == 0) {
            propagateAssert(linx, engine, mem);
        }
    }

    public void retractLeft(Index linx, Rete engine, WorkingMemory mem) throws RetractException {
        Map<Index, int[]> leftmem = mem.getBetaLeftMemory(this);
        int[] count = leftmem.remove(linx);
        // a count below zero marks a tuple that lost its last blocker while one of its own facts
        // was being retracted: it was never passed on, so there is nothing to take back
        if (count != null && count[0] == 0) {
            propagateRetract(linx, engine, mem);
        }
    }

    /** Whether one of the tuple's facts is being retracted (its own retract is on its way). */
    private static boolean dying(Index tuple, Rete engine) {
        for (Fact fact : tuple.getFacts()) {
            if (fact != null && engine.getRootNode().isRetracting(fact)) {
                return true;
            }
        }
        return false;
    }

    public void assertRightTuple(Index rinx, Rete engine, WorkingMemory mem)
            throws AssertException {
        Index key = prefix(rinx);
        Map<Index, Set<Index>> rightmem = mem.getBetaRightMemory(this);
        Set<Index> set = rightmem.computeIfAbsent(key, k -> new LinkedHashSet<>());
        if (!set.add(rinx)) {
            return;
        }
        Map<Index, int[]> leftmem = mem.getBetaLeftMemory(this);
        int[] count = leftmem.get(key);
        if (count != null) {
            count[0] = set.size();
            if (count[0] == 1) {
                try {
                    propagateRetract(key, engine, mem);
                } catch (RetractException e) {
                    throw new AssertException(this.label + " - " + e.getMessage());
                }
            }
        }
    }

    public void retractRightTuple(Index rinx, Rete engine, WorkingMemory mem)
            throws RetractException {
        Index key = prefix(rinx);
        Map<Index, Set<Index>> rightmem = mem.getBetaRightMemory(this);
        Set<Index> set = rightmem.get(key);
        if (set == null || !set.remove(rinx)) {
            return;
        }
        if (set.isEmpty()) {
            rightmem.remove(key);
        }
        Map<Index, int[]> leftmem = mem.getBetaLeftMemory(this);
        int[] count = leftmem.get(key);
        if (count != null) {
            count[0] = set.size();
            if (count[0] == 0 && dying(key, engine)) {
                // the blocker went because a fact of the tuple itself is being retracted: the
                // tuple goes too, so it is not unblocked (passing it on and taking it back made a
                // rule that had fired fire again)
                count[0] = -1;
            } else if (count[0] == 0) {
                try {
                    propagateAssert(key, engine, mem);
                } catch (AssertException e) {
                    throw new RetractException(this.label + " - " + e.getMessage());
                }
            }
        }
    }

    public void assertRight(Fact rfact, Rete engine, WorkingMemory mem) throws AssertException {}

    public void retractRight(Fact rfact, Rete engine, WorkingMemory mem) throws RetractException {}

    /** Replays the tuples that pass into a new successor. */
    public void addSuccessorNode(BaseJoin node, Rete engine, WorkingMemory mem)
            throws AssertException {
        if (addNode(node)) {
            Map<Index, int[]> leftmem = mem.getBetaLeftMemory(this);
            for (Map.Entry<Index, int[]> entry : leftmem.entrySet()) {
                if (entry.getValue()[0] == 0) {
                    node.assertLeft(entry.getKey(), engine, mem);
                }
            }
        }
    }

    public void addSuccessorNode(TerminalNode node, Rete engine, WorkingMemory mem)
            throws AssertException {
        if (addNode(node)) {
            Map<Index, int[]> leftmem = mem.getBetaLeftMemory(this);
            for (Map.Entry<Index, int[]> entry : leftmem.entrySet()) {
                if (entry.getValue()[0] == 0) {
                    node.assertFacts(entry.getKey(), engine, mem);
                }
            }
        }
    }

    public void clear(WorkingMemory mem) {
        Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
        leftmem.clear();
        Map<?, ?> rightmem = mem.getBetaRightMemory(this);
        rightmem.clear();
    }

    public String toString() {
        return this.label + " (" + this.prefixWidth + " outer facts)";
    }

    public String toPPString() {
        return this.label + " node " + this.nodeID;
    }
}
