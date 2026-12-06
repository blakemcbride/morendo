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
package org.morendo.rete.strategies;

import org.morendo.rete.Activation;
import org.morendo.rete.ActivationList;
import org.morendo.rete.Strategy;

/**
 * @author Peter Lin
 *     <p>Depth strategy is very similar to CLIPS depth strategy. The design of Strategies in
 *     Sumatra is inspired by CLIPS, but the implementation is quite different. In CLIPS, there's
 *     isn't really an interface and there isn't the concept of lazy comparison. Since Sumatra uses
 *     these concepts, the design and implementation is quite different. Depth strategy is often
 *     referred to as LIFO (Last In First Out). In rule engines like CLIPS that propogate in
 *     assertion order, the facts that were asserted earlier will propogate down the network before
 *     newer facts. In Sumatra, HashMaps are used, which means fact propogation is not gauranteed to
 *     follow assertion order. It's bad idea to rely on assertion order for proper rule functioning.
 *     This is especially true of real-time systems where facts change rapidly in non-deterministic
 *     ways. Rules should be written such that assertion order is not critical. In other words,
 *     regardless of the sequence the facts are asserted, the correct result is produced.
 */
public class DepthStrategy implements Strategy {

    /** */
    public DepthStrategy() {
        super();
    }

    public String getName() {
        return "depth";
    }

    @Override
    public boolean isFixed() {
        return true;
    }

    /** Current implementation will check which order the list is and call the appropriate method */
    public void addActivation(ActivationList thelist, Activation newActivation) {
        thelist.addActivation(newActivation);
    }

    /** Current implementation will check which order the list is and call the appropriate method */
    public Activation nextActivation(ActivationList thelist) {
        return thelist.nextActivation();
    }

    /**
     * The method first compares the salience. If the salience is equal, we then compare the
     * aggregate time.
     *
     * @param left
     * @param right
     * @return
     */
    /**
     * Positive when the left activation fires first. Higher salience first; then, as in CLIPS, the
     * most recent activation: the newer change (assertion, retraction, rule definition) first, and
     * among one change's activations the order of withinChange. (It used to compare the sums of the
     * fact ids, so a match of two old facts beat a new single fact, and a modified fact kept its
     * old place.)
     */
    public int compare(Activation left, Activation right) {
        if (right == null) {
            return 1;
        }
        int bySalience =
                Integer.compare(left.getRule().getSalience(), right.getRule().getSalience());
        if (bySalience != 0) {
            return bySalience;
        }
        int byChange = Long.compare(left.getChange(), right.getChange());
        if (byChange != 0) {
            return byChange;
        }
        return withinChange(left, right);
    }

    /**
     * Among the activations of one change: the earlier-defined rule first; for one rule, the more
     * recent facts, compared pattern by pattern from the first; then the earlier arrival. CLIPS
     * documents this order as open; this is what it does when the change enters a rule's first
     * pattern, and what makes a depth-first search such as Manners extend its newest partial
     * solution.
     */
    static int withinChange(Activation left, Activation right) {
        int byRule = Long.compare(right.getRule().getOrdinal(), left.getRule().getOrdinal());
        if (byRule != 0) {
            return byRule;
        }
        int byFacts = lex(left.getRecency(), right.getRecency());
        if (byFacts != 0) {
            return byFacts;
        }
        return Long.compare(right.getSequence(), left.getSequence());
    }

    /** Positive when the left tags are more recent at the first pattern where they differ. */
    static int lex(long[] left, long[] right) {
        int len = Math.min(left.length, right.length);
        for (int idx = 0; idx < len; idx++) {
            if (left[idx] != right[idx]) {
                return Long.compare(left[idx], right[idx]);
            }
        }
        return Integer.compare(left.length, right.length);
    }
}
