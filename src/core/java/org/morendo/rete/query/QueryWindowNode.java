package org.morendo.rete.query;

import org.morendo.rete.Fact;
import org.morendo.rete.Operator;
import org.morendo.rete.Rete;
import org.morendo.rete.Slot;
import org.morendo.rete.WorkingMemory;
import org.morendo.rete.exception.AssertException;
import org.morendo.rule.Defquery;

/**
 * The time window of a {@code temporal} element in a query: passes the facts asserted less than its
 * {@code relative-time} before the query runs.
 */
public final class QueryWindowNode extends QueryBaseAlphaCondition {

    /** The window in milliseconds. */
    private final long window;

    public QueryWindowNode(int id, long window) {
        super(id);
        this.window = window;
    }

    /** It compares no slot. */
    public void setOperator(Operator opr) {}

    /** It compares no slot. */
    public void setSlot(Slot sl) {}

    public void assertFact(Fact fact, Rete engine, WorkingMemory mem) throws AssertException {
        if (fact.timeStamp() > System.currentTimeMillis() - this.window) {
            propogateAssert(fact, engine, mem);
        }
    }

    public String hashString() {
        return "window:" + this.window;
    }

    public String toPPString() {
        return "asserted in the last " + this.window / 1000 + " s - useCount=" + this.useCount;
    }

    public String toString() {
        return toPPString();
    }

    public QueryBaseAlpha clone(Rete engine, Defquery query) {
        QueryWindowNode clone = new QueryWindowNode(engine.nextNodeId(), this.window);
        for (Object successor : this.successorNodes) {
            if (successor instanceof QueryBaseAlpha alpha) {
                clone.addNode(alpha.clone(engine, query));
            } else if (successor instanceof QueryBaseJoin join) {
                clone.addNode(join.clone(engine, query));
            } else if (successor instanceof QueryResultNode result) {
                clone.addNode(result.clone(engine, query));
            }
        }
        return clone;
    }
}
