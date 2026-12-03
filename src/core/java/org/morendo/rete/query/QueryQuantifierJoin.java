package org.morendo.rete.query;

import org.morendo.rete.BaseNode;
import org.morendo.rete.Binding;
import org.morendo.rete.Binding2;
import org.morendo.rete.Fact;
import org.morendo.rete.Index;
import org.morendo.rete.Rete;
import org.morendo.rete.WorkingMemory;
import org.morendo.rete.exception.AssertException;
import org.morendo.rule.Defquery;

import java.util.ArrayList;
import java.util.Map;

/**
 * The exists, only and multiple elements of a defquery. A query runs once over the facts, so, like
 * its not joins, this node keeps the tuples and facts that reach it while the facts are asserted
 * and decides in {@link #executeJoin}, once every fact is in: a tuple passes when the number of
 * facts matching it is one the element accepts (exists one or more, only exactly one, multiple two
 * or more), and only passes it with its matching fact, as in a rule. As the first condition the
 * node has no left input: it passes one tuple, the first matching fact, which the query's later
 * patterns find at row 0.
 *
 * <p>This replaced twelve query join classes that were never wired in.
 */
public final class QueryQuantifierJoin extends QueryBaseNot {

    /** Which element the node is. */
    public enum Kind {
        EXISTS,
        ONLY,
        MULTIPLE
    }

    private final Kind kind;

    private final boolean first;

    /**
     * @param kind the element
     * @param first whether it is the query's first condition, with no left input
     */
    public QueryQuantifierJoin(int id, Kind kind, boolean first) {
        super(id);
        this.kind = kind;
        this.first = first;
        this.binds = new Binding[0];
    }

    /** Whether a tuple with this many matching facts passes. */
    private boolean passes(int matches) {
        return switch (this.kind) {
            case EXISTS -> matches >= 1;
            case ONLY -> matches == 1;
            case MULTIPLE -> matches >= 2;
        };
    }

    public void assertLeft(Index linx, Rete engine, WorkingMemory mem) throws AssertException {
        Map<Index, Index> leftmem = mem.getQueryBetaMemory(this);
        leftmem.put(linx, linx);
    }

    public void assertRight(Fact rfact, Rete engine, WorkingMemory mem) throws AssertException {
        Map<Fact, Fact> rightmem = mem.getQueryRightMemory(this);
        rightmem.put(rfact, rfact);
    }

    public void executeJoin(Rete engine, WorkingMemory mem) throws AssertException {
        Map<Fact, Fact> rightmem = mem.getQueryRightMemory(this);
        if (this.first) {
            if (passes(rightmem.size())) {
                Fact fact = rightmem.keySet().iterator().next();
                propogateAssert(new Index(new Fact[] {fact}), engine, mem);
            }
            return;
        }
        Map<Index, Index> leftmem = mem.getQueryBetaMemory(this);
        for (Index linx : new ArrayList<>(leftmem.keySet())) {
            Fact match = null;
            int count = 0;
            for (Fact rfact : rightmem.keySet()) {
                if (evaluate(linx.getFacts(), rfact, engine)) {
                    if (count == 0) {
                        match = rfact;
                    }
                    // two decide every element: only fails, exists and multiple pass
                    if (++count == 2) {
                        break;
                    }
                }
            }
            if (passes(count)) {
                propogateAssert(this.kind == Kind.ONLY ? linx.add(match) : linx, engine, mem);
            }
        }
    }

    private boolean evaluate(Fact[] left, Fact right, Rete engine) {
        for (Binding bnd : this.binds) {
            boolean ok =
                    bnd instanceof Binding2 b2
                            ? b2.evaluate(left, right, engine)
                            : bnd.evaluate(left, right);
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    public String toString() {
        StringBuilder buf = new StringBuilder();
        buf.append("Query").append(this.kind).append(this.first ? " (first)" : "").append(" - ");
        for (int idx = 0; idx < this.binds.length; idx++) {
            if (idx > 0) {
                buf.append(" && ");
            }
            buf.append(this.binds[idx].toBindString());
        }
        return buf.toString();
    }

    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        buf.append("Query").append(this.kind).append('-').append(this.nodeID).append("> ");
        for (int idx = 0; idx < this.binds.length; idx++) {
            if (idx > 0) {
                buf.append(" && ");
            }
            buf.append(this.binds[idx].toPPString());
        }
        return buf.toString();
    }

    public QueryQuantifierJoin clone(Rete engine, Defquery query) {
        QueryQuantifierJoin clone =
                new QueryQuantifierJoin(engine.nextNodeId(), this.kind, this.first);
        Binding[] cloneBinding = new Binding[this.binds.length];
        for (int i = 0; i < this.binds.length; i++) {
            cloneBinding[i] = (Binding) this.binds[i].clone();
        }
        clone.binds = cloneBinding;
        clone.successorNodes = new BaseNode[this.successorNodes.length];
        for (int i = 0; i < this.successorNodes.length; i++) {
            if (this.successorNodes[i] instanceof QueryBaseAlpha alpha) {
                clone.successorNodes[i] = alpha.clone(engine, query);
            } else if (this.successorNodes[i] instanceof QueryBaseJoin join) {
                clone.successorNodes[i] = join.clone(engine, query);
            } else if (this.successorNodes[i] instanceof QueryResultNode result) {
                clone.successorNodes[i] = result.clone(engine, query);
            }
        }
        query.addNotNode(clone);
        return clone;
    }
}
