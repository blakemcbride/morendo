package org.morendo.rete;

import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.RetractException;

import java.util.ArrayList;
import java.util.Map;

/**
 * The joins of exists, only and multiple after the first condition. Every left tuple keeps the set
 * of right facts that match it (its BetaMemory); the tuple passes while the size of that set is one
 * the element accepts, and the tuple taken back is always the one that was passed on. The right
 * memory is a plain map of the facts that entered the node.
 *
 * <p>These replaced nine separate implementations that counted per hash bucket, which went wrong on
 * retracts they never saw, retracted a different tuple than they asserted and propagated again for
 * every match after the second.
 */
public abstract class QuantifierJoin extends BaseJoin {

    protected QuantifierJoin(int id) {
        super(id);
    }

    /** Whether a left tuple with this many matching facts passes. */
    protected abstract boolean passes(int matches);

    /** Whether the tuple passed on carries its matching fact (only) or is the left tuple alone. */
    protected boolean carriesFact() {
        return false;
    }

    public void clear(WorkingMemory mem) {
        mem.<Map<?, ?>>getBetaLeftMemory(this).clear();
        mem.<Map<?, ?>>getBetaRightMemory(this).clear();
    }

    public boolean evaluate(Fact[] left, Fact right, Rete engine) {
        for (Binding bnd : this.binds) {
            boolean ok =
                    bnd instanceof Binding2 b2
                            ? b2.matches(left, right, engine, false)
                            : bnd.evaluate(left, right);
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private Index output(BetaMemory bmem) {
        if (!carriesFact()) {
            return bmem.getIndex();
        }
        return bmem.getIndex().add((Fact) bmem.iterateRightFacts().next());
    }

    /** Adds or removes one match of a left tuple and passes on what that changes. */
    private void change(BetaMemory bmem, Fact fact, boolean add, Rete engine, WorkingMemory mem)
            throws AssertException, RetractException {
        boolean before = passes(bmem.matchCount());
        Index old = before ? output(bmem) : null;
        if (add) {
            bmem.addMatch(fact);
        } else {
            bmem.removeMatch(fact);
        }
        boolean after = passes(bmem.matchCount());
        if (before && after && !carriesFact()) {
            // the same tuple stands
            return;
        }
        if (before) {
            propagateRetract(old, engine, mem);
        }
        if (after) {
            propagateAssert(output(bmem), engine, mem);
        }
    }

    public void assertLeft(Index linx, Rete engine, WorkingMemory mem) throws AssertException {
        JoinMemory<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
        if (leftmem.containsKey(linx)) {
            return;
        }
        BetaMemory bmem = new BetaMemoryImpl(linx, engine);
        leftmem.put(linx, bmem);
        JoinMemory<Fact, Fact> rightmem = mem.getBetaRightMemory(this);
        for (Fact f : rightmem.matching(leftmem.indexOf(linx))) {
            if (evaluate(linx.getFacts(), f, engine)) {
                bmem.addMatch(f);
            }
        }
        if (passes(bmem.matchCount())) {
            propagateAssert(output(bmem), engine, mem);
        }
    }

    public void assertRight(Fact rfact, Rete engine, WorkingMemory mem) throws AssertException {
        JoinMemory<Fact, Fact> rightmem = mem.getBetaRightMemory(this);
        if (rightmem.containsKey(rfact)) {
            return;
        }
        rightmem.put(rfact, rfact);
        JoinMemory<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
        for (BetaMemory bmem : new ArrayList<>(leftmem.matching(rightmem.indexOf(rfact)))) {
            if (evaluate(bmem.getLeftFacts(), rfact, engine)) {
                try {
                    change(bmem, rfact, true, engine, mem);
                } catch (RetractException e) {
                    throw new AssertException(e.getMessage(), e);
                }
            }
        }
    }

    public void retractLeft(Index linx, Rete engine, WorkingMemory mem) throws RetractException {
        Map<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
        BetaMemory bmem = leftmem.remove(linx);
        // a tuple this node never saw (an upstream join passing on a retract) is no error
        if (bmem != null && passes(bmem.matchCount())) {
            propagateRetract(output(bmem), engine, mem);
        }
    }

    public void retractRight(Fact rfact, Rete engine, WorkingMemory mem) throws RetractException {
        JoinMemory<Fact, Fact> rightmem = mem.getBetaRightMemory(this);
        EqHashIndex inx = rightmem.indexOf(rfact);
        if (rightmem.remove(rfact) == null) {
            return;
        }
        JoinMemory<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
        for (BetaMemory bmem : new ArrayList<>(leftmem.matching(inx))) {
            if (bmem.matched(rfact)) {
                try {
                    change(bmem, rfact, false, engine, mem);
                } catch (AssertException e) {
                    throw new RetractException(e.getMessage(), e);
                }
            }
        }
    }
}
