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

/**
 * @author Peter Lin
 *     <p>ExistJoin is implemented differently than how CLIPS does it. According to CLIPS beginners
 *     guide, Exist is convert to (not (not (blah) ) ). Rather than do that, I'm experimenting with
 *     a specialized Existjoin node instead. The benefit is reduce memory and fewer nodes in the
 *     network.
 */
public class ExistPredJoin extends QuantifierJoin {

    /** */
    public ExistPredJoin(int id) {
        super(id);
    }

    @Override
    protected boolean passes(int matches) {
        return matches >= 1;
    }

    /**
     * simple implementation for toString. may need to change the format later so it looks nicer.
     */
    public String toString() {
        StringBuilder buf = new StringBuilder();
        buf.append("ExistPredJoin - ");
        for (int idx = 0; idx < this.binds.length; idx++) {
            if (idx > 0) {
                buf.append(" && ");
            }
            buf.append(this.binds[idx].toBindString());
        }
        return buf.toString();
    }

    /** The current implementation is similar to BetaNode */
    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        buf.append("<node-" + this.nodeID + "> Exist - ");
        if (binds != null && binds.length > 0) {
            for (int idx = 0; idx < this.binds.length; idx++) {
                if (idx > 0) {
                    buf.append(" && ");
                }
                buf.append(this.binds[idx].toPPString());
            }
        } else {
            buf.append(" no joins ");
        }
        return buf.toString();
    }
}
