package org.morendo.rete;

import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.RetractException;
import org.morendo.rete.util.NodeUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Temporal Interval Node is used for temporal patterns that use a set interval. It is different
 * than TemporalEqNode, which propogates partial matches down the network immediately.
 *
 * <p>As the name suggests, the node will collect the partial matches for a set interval. The node
 * does this lazily and does not use a timer or thread to trigger propogation.
 *
 * @author woolfel
 */
public class TemporalIntervalNode extends AbstractTemporalNode {

    /** */
    private long interval = 0;

    private long lastTime = 0;
    private long nextTime = 0;
    private Map<Object, Object> partialMatches = null;
    private Function function = null;
    private BigDecimal count = new BigDecimal(0);
    private ValueParam p1 = new ValueParam();
    private Parameter[] params = null;

    public TemporalIntervalNode(int id, Rete engine) {
        super(id);
        partialMatches = engine.newLinkedHashmap(String.valueOf(id));
        this.lastTime = System.currentTimeMillis();
        this.nextTime = lastTime + interval;
    }

    /*
     * The left memory holds a BetaMemory per tuple: the right facts it was joined with and passed
     * on (when the interval released them). A retract takes those back, whatever the right memory
     * holds now: stale facts are dropped from it, and a retract that looked there missed the
     * combinations they had made.
     */
    public void assertLeft(Index linx, Rete engine, WorkingMemory mem) throws AssertException {
        long time = getRightTime();
        Map<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
        leftmem.put(linx, new BetaMemoryImpl(linx, engine));
        EqHashIndex inx = new EqHashIndex(NodeUtils.getLeftValues(hashBinds(), linx.getFacts()));
        TemporalHashedAlphaMem rightmem = mem.getBetaRightMemory(this);
        Iterator<?> itr = rightmem.iterator(inx);
        if (itr != null) {
            List<Fact> stale = new ArrayList<>();
            while (itr.hasNext()) {
                Fact vl = (Fact) itr.next();
                if (vl != null) {
                    if (vl.timeStamp() > time) {
                        if (matches(linx.getFacts(), vl, engine)) {
                            Index newindx = linx.add(vl);
                            this.partialMatches.put(newindx, newindx);
                        }
                    } else {
                        stale.add(vl);
                    }
                }
            }
            // they join nothing more, but the matches they made while they were fresh still wait
            // for the interval (those were dropped, so this tuple emptied the batch it released)
            for (Fact vl : stale) {
                rightmem.removePartialMatch(inx, vl);
            }
        }
        // the node should only propogate if it has reached the interval
        this.propogateAssert(engine, mem);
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
        Iterator<BetaMemory> itr = leftmem.values().iterator();
        while (itr.hasNext()) {
            BetaMemory bmem = itr.next();
            if (this.evaluate(bmem.getLeftFacts(), rfact, time, engine)) {
                Index newindx = bmem.getIndex().add(rfact);
                this.partialMatches.put(newindx, newindx);
            } else if (!fresh(bmem.getLeftFacts(), time)) {
                // a tuple out of its window joins nothing more; it stays while combinations it
                // passed on stand, for its retract to take them back, or wait to be passed on
                if (bmem.matchCount() == 0 && !isWaiting(bmem.getIndex())) {
                    itr.remove();
                }
            }
        }
        this.propogateAssert(engine, mem);
    }

    /** retract will evaluate and propogate retract immediately */
    public void retractLeft(Index linx, Rete engine, WorkingMemory mem) throws RetractException {
        Map<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
        BetaMemory bmem = leftmem.remove(linx);
        // a match not yet released must not be released later
        removeFromPartialMatches(linx);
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

    /** retract will evaluate and propogate retract immediately */
    public void retractRight(Fact rfact, Rete engine, WorkingMemory mem) throws RetractException {
        EqHashIndex inx = new EqHashIndex(NodeUtils.getRightValues(hashBinds(), rfact));
        TemporalHashedAlphaMem rightmem = mem.getBetaRightMemory(this);
        // first we remove the fact from the right
        rightmem.removePartialMatch(inx, rfact);
        // a match not yet released must not be released later
        removeFromPartialMatches(rfact);
        Map<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
        for (BetaMemory bmem : new ArrayList<>(leftmem.values())) {
            if (bmem.matched(rfact)) {
                bmem.removeMatch(rfact);
                propagateRetract(bmem.getIndex().add(rfact), engine, mem);
            }
        }
    }

    public boolean evaluate(Fact[] leftlist, Fact right, Rete engine) {
        boolean eval = true;
        // we iterate over the binds and evaluate the facts
        for (int idx = 0; idx < this.binds.length; idx++) {
            Binding bnd = binds[idx];
            if (bnd instanceof Binding2 binding2) {
                eval = binding2.matches(leftlist, right, engine, false);
            } else {
                eval = bnd.evaluate(leftlist, right);
            }
            if (!eval) {
                break;
            }
        }
        return eval;
    }

    protected void propogateAssert(Rete engine, WorkingMemory mem) throws AssertException {
        long now = System.currentTimeMillis();
        // if we have partial matches and the current time is greater than
        // the last time + interval
        if (now > nextTime) {
            List<?> proplist;
            if (this.function != null) {
                // the function chooses which of the collected matches to pass on
                ((ValueParam) params[1])
                        .setValue(new ArrayList<Object>(this.partialMatches.values()));
                ReturnVector rv = this.function.executeFunction(engine, params);
                proplist = (List<?>) rv.firstReturnValue().getValue();
            } else {
                // without a function every collected match is passed on
                proplist = new ArrayList<Object>(this.partialMatches.values());
            }
            Map<Index, BetaMemory> leftmem = mem.getBetaLeftMemory(this);
            for (Object released : proplist) {
                Index match = (Index) released;
                Fact[] facts = match.getFacts();
                // recorded on its tuple, which the retracts read
                BetaMemory bmem =
                        leftmem.get(new Index(java.util.Arrays.copyOf(facts, facts.length - 1)));
                if (bmem != null) {
                    bmem.addMatch(facts[facts.length - 1]);
                }
                this.propagateAssert(match, engine, mem);
            }
            proplist.clear();
            this.partialMatches.clear();
            // at the end we set the last time to now and set the next time
            this.lastTime = now;
            this.nextTime = now + interval;
        }
    }

    /** Whether a match the tuple made waits for the interval. */
    private boolean isWaiting(Index tuple) {
        return this.partialMatches.values().stream()
                .anyMatch(match -> ((Index) match).partialMatch(tuple));
    }

    /**
     * method will iterate over the partial matches and remove any that are expired
     *
     * @param index
     */
    protected void removeFromPartialMatches(Index index) {
        Collection<?> c = this.partialMatches.values();
        Iterator<?> itr = c.iterator();
        while (itr.hasNext()) {
            Index pindex = (Index) itr.next();
            if (pindex.partialMatch(index)) {
                itr.remove();
            }
        }
    }

    protected void removeFromPartialMatches(Fact fact) {
        Collection<?> c = this.partialMatches.values();
        Iterator<?> itr = c.iterator();
        while (itr.hasNext()) {
            Index pindex = (Index) itr.next();
            if (pindex.partialMatch(fact)) {
                itr.remove();
            }
        }
    }

    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        buf.append("TemporalIntervalNode-" + this.nodeID + "> ");
        buf.append("interval " + this.interval / 1000 + " s, ");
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

    public String toString() {
        StringBuilder buf = new StringBuilder();
        buf.append("TemporalIntervalNode-" + this.nodeID + "> ");
        buf.append("interval " + this.interval + " ms, ");
        buf.append(
                "left=" + this.leftElapsedTime + " ms, right=" + this.rightElapsedTime + " ms - ");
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

    public Function getFunction() {
        return function;
    }

    public void setFunction(Function function) {
        this.function = function;
        this.params = new Parameter[2];
        ValueParam p2 = new ValueParam();
        params[0] = p1;
        params[1] = p2;
    }

    public long getInterval() {
        return interval;
    }

    public void setInterval(long interval) {
        this.interval = interval;
        // the first batch waits for a whole interval too
        this.nextTime = this.lastTime + interval;
    }

    public BigDecimal getCount() {
        return count;
    }

    public void setCount(BigDecimal count) {
        this.count = count;
        this.p1.setValue(this.count);
    }
}
