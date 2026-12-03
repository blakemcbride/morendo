package org.morendo.rete;

import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.RetractException;
import org.morendo.rete.util.NodeUtils;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class TemporalEqNode extends AbstractTemporalNode {

    /** */
    public TemporalEqNode(int id) {
        super(id);
    }

    /*
     * The left memory holds a BetaMemory per tuple: the right facts it was joined with and passed
     * on. A retract takes those back, whatever the right memory holds now: a stale right fact is
     * dropped from the right memory when a newer tuple meets it, and a retract that looked there
     * missed the combinations it made with older tuples.
     */
    public void assertLeft(Index linx, Rete engine, WorkingMemory mem) throws AssertException {
        long time = getRightTime();
        Map<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
        BetaMemory bmem = new BetaMemoryImpl(linx, engine);
        leftmem.put(linx, bmem);
        EqHashIndex inx = new EqHashIndex(NodeUtils.getLeftValues(hashBinds(), linx.getFacts()));
        TemporalHashedAlphaMem rightmem = mem.getBetaRightMemory(this);
        Iterator<?> itr = rightmem.iterator(inx);
        if (itr != null) {
            List<Fact> stale = new ArrayList<>();
            while (itr.hasNext()) {
                Fact vl = (Fact) itr.next();
                if (vl == null) {
                    continue;
                }
                if (vl.timeStamp() <= time) {
                    // out of the window for this and every later tuple
                    stale.add(vl);
                } else if (matches(linx.getFacts(), vl, engine)) {
                    bmem.addMatch(vl);
                    this.propagateAssert(linx.add(vl), engine, mem);
                }
            }
            for (Fact vl : stale) {
                rightmem.removePartialMatch(inx, vl);
            }
        }
    }

    public void assertRight(Fact rfact, Rete engine, WorkingMemory mem) throws AssertException {
        if (rfact.timeStamp() <= getRightTime()) {
            // a fact already out of the window, replayed into a rule defined after it, joins
            // nothing (a new fact is always inside it; an old one used to match)
            return;
        }
        long time = getLeftTime();
        TemporalHashedAlphaMem rightmem = mem.getBetaRightMemory(this);
        EqHashIndex inx = new EqHashIndex(NodeUtils.getRightValues(hashBinds(), rfact));
        rightmem.addPartialMatch(inx, rfact, engine);
        Map<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
        // since there may be key collisions, we iterate over the values of the HashMap
        for (BetaMemory bmem : new ArrayList<>(leftmem.values())) {
            // a combination is passed on once; one that does not match was never passed on,
            // so nothing is retracted for it
            if (this.evaluate(bmem.getLeftFacts(), rfact, time, engine)) {
                bmem.addMatch(rfact);
                this.propagateAssert(bmem.getIndex().add(rfact), engine, mem);
            }
        }
    }

    public void retractLeft(Index linx, Rete engine, WorkingMemory mem) throws RetractException {
        Map<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
        BetaMemory bmem = leftmem.remove(linx);
        if (bmem == null) {
            return;
        }
        List<Fact> joined = new ArrayList<>();
        for (Iterator<?> itr = bmem.iterateRightFacts(); itr.hasNext(); ) {
            joined.add((Fact) itr.next());
        }
        for (Fact right : joined) {
            propagateRetract(linx.add(right), engine, mem);
        }
    }

    public void retractRight(Fact rfact, Rete engine, WorkingMemory mem) throws RetractException {
        EqHashIndex inx = new EqHashIndex(NodeUtils.getRightValues(hashBinds(), rfact));
        TemporalHashedAlphaMem rightmem = mem.getBetaRightMemory(this);
        // first we remove the fact from the right
        rightmem.removePartialMatch(inx, rfact);
        // then every combination it made goes, whatever the time now
        Map<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
        for (BetaMemory bmem : new ArrayList<>(leftmem.values())) {
            if (bmem.matched(rfact)) {
                bmem.removeMatch(rfact);
                propagateRetract(bmem.getIndex().add(rfact), engine, mem);
            }
        }
    }

    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        buf.append("TemporalEqNode-" + this.nodeID + "> ");
        buf.append(
                "left="
                        + this.leftElapsedTime / 1000
                        + " s, right="
                        + this.rightElapsedTime / 1000
                        + " s - ");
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

    @Override
    public String toString() {
        StringBuilder buf = new StringBuilder();
        buf.append("TemporalEqNode-" + this.nodeID + "> ");
        buf.append(
                "left="
                        + this.leftElapsedTime / 1000
                        + " s, right="
                        + this.rightElapsedTime / 1000
                        + " s - ");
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
