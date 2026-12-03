/*
 * Copyright 2002-2009 Jamocha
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
package org.morendo.rete.functions;

import org.morendo.rete.DefaultWM;
import org.morendo.rete.util.NodeComparator;

import java.util.ArrayList;
import java.util.Iterator;

/**
 * A base class with methods that perform common operations like getting the nodes and sorting them
 * by node id.
 *
 * @author Peter Lin
 */
public abstract class BaseMatchFunction {

    private static NodeComparator compare = new NodeComparator();

    protected ArrayList<Object> getSortedAlphaNodes(DefaultWM wm) {
        ArrayList<Object> alphaNodes = new ArrayList<>();
        Iterator<?> itr = wm.getAllAlphaMemories().keySet().iterator();
        while (itr.hasNext()) {
            Object n = itr.next();
            if (n instanceof org.morendo.rete.BaseAlpha) {
                alphaNodes.add(n);
            }
        }
        java.util.Collections.sort(alphaNodes, compare);
        return alphaNodes;
    }

    protected ArrayList<Object> getSortedBetaNodes(DefaultWM wm) {
        ArrayList<Object> betaNodes = new ArrayList<>();
        Iterator<?> itr = wm.getAllBetaLeftMemories().keySet().iterator();
        while (itr.hasNext()) {
            Object n = itr.next();
            // joins only: an alpha node with a memory of this kind (a NumericAlphaNode of a
            // slot predicate) was cast to a join, ClassCastException
            if (n instanceof org.morendo.rete.BaseJoin && !betaNodes.contains(n)) {
                betaNodes.add(n);
            }
        }
        itr = wm.getAllBetaRightMemories().keySet().iterator();
        while (itr.hasNext()) {
            Object n = itr.next();
            // joins only: an alpha node with a memory of this kind (a NumericAlphaNode of a
            // slot predicate) was cast to a join, ClassCastException
            if (n instanceof org.morendo.rete.BaseJoin && !betaNodes.contains(n)) {
                betaNodes.add(n);
            }
        }
        java.util.Collections.sort(betaNodes, compare);
        return betaNodes;
    }
}
