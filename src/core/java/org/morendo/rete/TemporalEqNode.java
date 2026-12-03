package org.morendo.rete;

import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.RetractException;
import org.morendo.rete.util.NodeUtils;

import java.util.Iterator;
import java.util.Map;

public class TemporalEqNode extends AbstractTemporalNode {

    /** */
    public TemporalEqNode(int id) {
        super(id);
    }

    public void assertLeft(Index linx, Rete engine, WorkingMemory mem) throws AssertException {
        long time = getRightTime();
        Map<Index, Index> leftmem = mem.getBetaLeftMemory(this);
        leftmem.put(linx, linx);
        EqHashIndex inx = new EqHashIndex(NodeUtils.getLeftValues(hashBinds(), linx.getFacts()));
        TemporalHashedAlphaMem rightmem = mem.getBetaRightMemory(this);
        Iterator<?> itr = rightmem.iterator(inx);
        if (itr != null) {
            while (itr.hasNext()) {
                Fact vl = (Fact) itr.next();
                if (vl == null) {
                    continue;
                }
                if (vl.timeStamp() <= time) {
                    // stale: it never joined this tuple, so there is nothing to retract
                    rightmem.removePartialMatch(inx, vl);
                } else if (matches(linx.getFacts(), vl, engine)) {
                    this.propagateAssert(linx.add(vl), engine, mem);
                }
            }
        }
    }

    public void assertRight(Fact rfact, Rete engine, WorkingMemory mem) throws AssertException {
        long time = getLeftTime();
        TemporalHashedAlphaMem rightmem = mem.getBetaRightMemory(this);
        EqHashIndex inx = new EqHashIndex(NodeUtils.getRightValues(hashBinds(), rfact));
        rightmem.addPartialMatch(inx, rfact, engine);
        Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
        // since there may be key collisions, we iterate over the values of the HashMap
        for (Object value : new java.util.ArrayList<>(leftmem.values())) {
            Index linx = (Index) value;
            // a combination is passed on once; one that does not match was never passed on,
            // so nothing is retracted for it
            if (this.evaluate(linx.getFacts(), rfact, time, engine)) {
                this.propagateAssert(linx.add(rfact), engine, mem);
            }
        }
    }

    public void retractLeft(Index linx, Rete engine, WorkingMemory mem) throws RetractException {
        Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
        leftmem.remove(linx);
        EqHashIndex eqinx = new EqHashIndex(NodeUtils.getLeftValues(hashBinds(), linx.getFacts()));
        TemporalHashedAlphaMem rightmem = mem.getBetaRightMemory(this);
        Iterator<?> itr = rightmem.iterator(eqinx);
        if (itr != null) {
            while (itr.hasNext()) {
                Fact right = (Fact) itr.next();
                if (matches(linx.getFacts(), right, engine)) {
                    propagateRetract(linx.add(right), engine, mem);
                }
            }
        }
    }

    public void retractRight(Fact rfact, Rete engine, WorkingMemory mem) throws RetractException {
        EqHashIndex inx = new EqHashIndex(NodeUtils.getRightValues(hashBinds(), rfact));
        TemporalHashedAlphaMem rightmem = mem.getBetaRightMemory(this);
        // first we remove the fact from the right
        rightmem.removePartialMatch(inx, rfact);
        // then every combination it made goes, whatever the time now (it used to retract only
        // inside the window, so an activation outlived its fact)
        Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
        for (Object value : new java.util.ArrayList<>(leftmem.values())) {
            Index linx = (Index) value;
            if (matches(linx.getFacts(), rfact, engine)) {
                propagateRetract(linx.add(rfact), engine, mem);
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
