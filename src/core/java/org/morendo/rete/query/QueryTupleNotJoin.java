package org.morendo.rete.query;

import org.morendo.rete.Fact;
import org.morendo.rete.Index;
import org.morendo.rete.Rete;
import org.morendo.rete.TupleNotJoin;
import org.morendo.rete.WorkingMemory;
import org.morendo.rete.exception.AssertException;
import org.morendo.rule.Defquery;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;

/**
 * The end of a {@code (not (and CE+))} group of a defquery, or of an {@code only} or {@code
 * multiple} group. Its left input is the tuples entering the group; the tuples the group's elements
 * make of them arrive at its {@link Input} and are counted by the entering tuple they extend. Like
 * the query's other not joins it decides in {@link #executeJoin}, once every fact is in: an
 * entering tuple passes, unchanged, when the group matched it as often as wanted.
 */
public final class QueryTupleNotJoin extends QueryBaseNot {

    /** The number of facts in an entering tuple. */
    private final int width;

    private final TupleNotJoin.Count wanted;

    private final Input input;

    public QueryTupleNotJoin(int id, int inputId, int width, TupleNotJoin.Count wanted) {
        super(id);
        this.width = width;
        this.wanted = wanted;
        this.input = new Input(inputId);
    }

    /** The node that takes the tuples of the group's last element. */
    public Input getInput() {
        return this.input;
    }

    public void assertLeft(Index linx, Rete engine, WorkingMemory mem) throws AssertException {
        mem.<Map<Index, Index>>getQueryBetaMemory(this).put(linx, linx);
    }

    /** The group's tuples come through the input node. */
    public void assertRight(Fact rfact, Rete engine, WorkingMemory mem) throws AssertException {}

    public void executeJoin(Rete engine, WorkingMemory mem) throws AssertException {
        Map<Index, Index> entering = mem.getQueryBetaMemory(this);
        Map<Index, Integer> counts = mem.getQueryBetaMemory(this.input);
        for (Index tuple : new ArrayList<>(entering.keySet())) {
            if (this.wanted.passes(counts.getOrDefault(tuple, 0))) {
                propogateAssert(tuple, engine, mem);
            }
        }
    }

    public String toString() {
        return "Query group, wanted: " + this.wanted;
    }

    public String toPPString() {
        return "QueryGroup-" + this.nodeID + "> " + this.wanted;
    }

    /** A query runs on the network it was compiled with; nothing copies it. */
    public QueryTupleNotJoin clone(Rete engine, Defquery query) {
        throw new UnsupportedOperationException("a query with a group is not copied");
    }

    /** Counts the group's tuples by the entering tuple they begin with. */
    public final class Input extends QueryBaseJoin {

        private Input(int id) {
            super(id);
        }

        public void assertLeft(Index linx, Rete engine, WorkingMemory mem) throws AssertException {
            Fact[] facts = linx.getFacts();
            Index entering =
                    facts.length == QueryTupleNotJoin.this.width
                            ? linx
                            : new Index(Arrays.copyOf(facts, QueryTupleNotJoin.this.width));
            mem.<Map<Index, Integer>>getQueryBetaMemory(this).merge(entering, 1, Integer::sum);
        }

        public void assertRight(Fact rfact, Rete engine, WorkingMemory mem)
                throws AssertException {}

        public String toString() {
            return "input of group " + QueryTupleNotJoin.this.nodeID;
        }

        public String toPPString() {
            return toString();
        }

        public QueryBaseJoin clone(Rete engine, Defquery query) {
            throw new UnsupportedOperationException("a query with a group is not copied");
        }
    }
}
