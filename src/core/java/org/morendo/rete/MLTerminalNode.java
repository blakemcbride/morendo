/*
 * Copyright 2002-2009 Peter Lin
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

import java.util.Map;

/**
 * @author Peter Lin
 *     <p>MLTerminalNode provides Modication logic functionality.
 */
public class MLTerminalNode extends TerminalNode2 {

    /** */
    private boolean noAgenda = false;

    /**
     * @param id
     */
    public MLTerminalNode(int id, Rule rl) {
        super(id, rl);
        this.theRule = rl;
    }

    /**
     * Activates the rule for a match when the current time is within the rule's effective and
     * expiration dates, each of which may be unset (0). The match is recorded in the terminal
     * memory, and stays there once it has fired: that record is what the modification actions are
     * run for when the match goes.
     *
     * @param facts
     * @param engine
     */
    public void assertFacts(Index inx, Rete engine, WorkingMemory mem) {
        if (expired(inx, engine)) {
            return;
        }
        long time = System.currentTimeMillis();
        long effective = this.theRule.getEffectiveDate();
        long expiration = this.theRule.getExpirationDate();
        // either date alone counts too (an effective date alone used to be ignored)
        if ((effective > 0 && time < effective) || (expiration > 0 && time > expiration)) {
            return;
        }
        LinkedActivation act = new LinkedActivation(this.theRule, inx);
        act.setTerminalNode(this);
        Map<Index, Activation> tmem = mem.getTerminalMemory(this);
        tmem.put(act.getIndex(), act);
        if (!this.noAgenda) {
            // add the activation to the current module's activation list.
            engine.getAgenda().addActivation(act);
        } else {
            // once the assertion has finished propagating, as NoAgendaTNode
            engine.fireAfterPropagation(act);
        }
    }

    /**
     * The match is gone. If its activation has not fired, it is taken off the agenda (or out of the
     * no-agenda queue); if it fired, a ModificationActivation runs the rule's corrective actions. A
     * match this node never activated (a join may pass on the retract of a tuple it never passed
     * on, and a match outside the rule's dates is not recorded) has nothing to undo: reading a
     * missing entry as "already fired" ran the actions for matches that never fired.
     *
     * @param facts
     * @param engine
     */
    public void retractFacts(Index inx, Rete engine, WorkingMemory mem) {
        Map<Index, Activation> tmem = mem.getTerminalMemory(this);
        LinkedActivation act = (LinkedActivation) tmem.remove(inx);
        if (act == null) {
            return;
        }
        if (!act.isFired()) {
            if (this.noAgenda) {
                engine.cancelPendingFiring(this, inx);
            } else {
                engine.getAgenda().removeActivation(act);
            }
            return;
        }
        ModificationActivation modact = new ModificationActivation(this.theRule, inx);
        if (this.noAgenda) {
            // at once, as the actions were: a cube kept a retracted row until the next fire, and
            // for good when another module was in focus
            engine.fireAfterPropagation(modact);
        } else if (!engine.isRestoring()) {
            engine.getAgenda().addActivation(modact);
        }
    }

    /**
     * As for any no-agenda rule there is nothing to refresh: the match was put on the agenda and
     * counted as not fired, so a cube kept the row of a fact retracted after it.
     */
    @Override
    public int refresh(Rete engine, WorkingMemory mem) {
        return this.noAgenda ? 0 : super.refresh(engine, mem);
    }

    /** A fired match stays in the memory, marked fired; see {@link #retractFacts}. */
    public void removeActivation(WorkingMemory mem, LinkedActivation activation) {
        activation.setFired(true);
    }

    public void setNoAgenda(boolean noAgenda) {
        this.noAgenda = noAgenda;
    }

    public boolean getNoAgenda() {
        return this.noAgenda;
    }
}
