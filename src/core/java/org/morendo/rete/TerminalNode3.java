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
package org.morendo.rete;

import org.morendo.rule.Rule;

/**
 * @author Peter Lin
 *     <p>TerminalNode3 is for rules that have an effective and expiration date. When rules do not
 *     have it set, we don't bother checking. If it does, we make sure a new activation is added
 *     only if the rule is within the the two dates.
 */
public class TerminalNode3 extends TerminalNode2 {

    /** */

    /**
     * @param id
     */
    public TerminalNode3(int id, Rule rl) {
        super(id, rl);
        this.theRule = rl;
    }

    /**
     * The implementation checks to see if the rule is active before it tries to assert the fact. It
     * checks in the following order. 1. is the expiration date greater than zero 2. is the current
     * time > the effective date 3. is the current time < the expiration date
     *
     * @param facts
     * @param engine
     */
    public void assertFacts(Index inx, Rete engine, WorkingMemory mem) {
        if (expired(inx, engine)) {
            return;
        }
        long time = System.currentTimeMillis();
        // no expiration date (0) means no end
        if (time > this.theRule.getEffectiveDate()
                && (this.theRule.getExpirationDate() <= 0
                        || time < this.theRule.getExpirationDate())) {
            activate(inx, engine, mem);
        }
    }

    /**
     * The implementation tries to remove the activation and doesn't check the effective and
     * expiration date. this is just in case the engine is running near midnight. If the activation
     * was added right before mid night, we still need to remove it to be safe.
     *
     * @param facts
     * @param engine
     */
    public void retractFacts(Index inx, Rete engine, WorkingMemory mem) {
        super.retractFacts(inx, engine, mem);
    }
}
