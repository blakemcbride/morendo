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

import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.RetractException;
import org.morendo.rete.measures.AggregateMeasure;
import org.morendo.rete.measures.Measure;
import org.morendo.rete.util.NodeUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.Map;

/**
 * @author Peter Lin
 *     <p>HashedBetaNode indexes the right input to improve cross product performance.
 */
public class CubeQueryBNode extends BaseJoin {

    /** */
    private CubeFact cubeFact = null;

    private Binding[] numericBindings = null;
    private CubeBinding[] measureBindings = null;
    private CubeBinding[] dimensionBindings = null;
    private final CubeFilters filters;

    public CubeQueryBNode(int id, CubeFilters filters) {
        super(id);
        this.filters = filters;
    }

    public void setNumericBindings(Binding[] bindings) {
        this.numericBindings = bindings;
    }

    public Binding[] getNumericBindings() {
        return this.numericBindings;
    }

    public void setMeasureBindings(CubeBinding[] measureBindings) {
        this.measureBindings = measureBindings;
    }

    public CubeBinding[] getMeasureBindings() {
        return this.measureBindings;
    }

    public void setDimensionBindings(CubeBinding[] dimensionBindings) {
        this.dimensionBindings = dimensionBindings;
    }

    public CubeBinding[] getDimensionBindings() {
        return this.dimensionBindings;
    }

    /**
     * assertLeft takes an array of facts. Since the next join may be joining against one or more
     * objects, we need to pass all previously matched facts.
     *
     * @param factInstance
     * @param engine
     */
    public void assertLeft(Index linx, Rete engine, WorkingMemory mem) throws AssertException {
        Map<EqHashIndex, Map<?, ?>> leftmem = mem.getBetaLeftMemory(this);
        // first we create the hashIndex and put it in the left memory
        EqHashIndex eqIndex =
                NodeUtils.cubeKey(
                        this.binds, this.filters.keys(this.numericBindings), linx.getFacts());
        @SuppressWarnings("unchecked")
        Map<Object, Object> values = (Map<Object, Object>) leftmem.get(eqIndex);
        if (values == null) {
            values = engine.newMap();
            leftmem.put(eqIndex, values);
        }
        values.put(linx, linx);

        // if we have a CubeFact proceed, otherwise do nothing
        if (cubeFact != null) {
            // if the CubeFact has propagated down, we need to check for cached
            // value before querying the cube
            CubeHashMemoryImpl rightmem = mem.getBetaRightMemory(this);
            if (rightmem.count(eqIndex) > 0) {
                // cached version already exists, so just propagate
                Iterator<?> itr = rightmem.iterator(eqIndex);
                while (itr.hasNext()) {
                    Fact f = (Fact) itr.next();
                    this.propagateAssert(linx.add(f), engine, mem);
                }
            } else {
                Cube c = (Cube) cubeFact.getObjectInstance();
                ResultsetFact rsFact = answer(linx, c, engine, mem);
                if (rsFact != null) {
                    // cache the ResultsetFact
                    rightmem.addPartialMatch(eqIndex, rsFact, engine);
                    this.propagateAssert(linx.add(rsFact), engine, mem);
                }
            }
        }
    }

    /**
     * Since a Cube is asserted when it is defined, it will always propagate down the network before
     * other facts. This means when the right input is triggered, we "might" not need to iterate
     * over the left memories. For now it will, but that's one thing we can optimize later on.
     *
     * @param factInstance
     * @param engine
     */
    public void assertRight(Fact rfact, Rete engine, WorkingMemory mem) throws AssertException {
        // first set the reference to CubeFact
        this.cubeFact = (CubeFact) rfact;
        CubeHashMemoryImpl rightmem = mem.getBetaRightMemory(this);

        // query the cube for the data
        Cube cube = (Cube) cubeFact.getObjectInstance();

        Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
        // Get the partial matches on the side side using the EqHashIndex as the key
        Iterator<?> indexItr = leftmem.keySet().iterator();
        while (indexItr.hasNext()) {
            EqHashIndex eqIndex = (EqHashIndex) indexItr.next();
            Map<?, ?> values = (Map<?, ?>) leftmem.get(eqIndex);
            // if the EqHashIndex has values, we execute the query once
            if (values.size() > 0) {
                // we create a new
                ArrayList<?> matchValues = new ArrayList<>(values.values());
                // get the first match, so we can use it to query the cube
                Index linx = (Index) matchValues.get(0);
                ResultsetFact rsFact = answer(linx, cube, engine, mem);
                if (rsFact != null) {
                    // cache the ResultsetFact
                    rightmem.addPartialMatch(eqIndex, rsFact, engine);
                    // iterate over all Index with the given EqHashIndex
                    for (int idx = 0; idx < matchValues.size(); idx++) {
                        linx = (Index) matchValues.get(idx);
                        this.propagateAssert(linx.add(rsFact), engine, mem);
                    }
                }
                // every group is queried (a break here stopped after the first one)
            }
        }
    }

    /**
     * Retracting left uses EqHashIndex to look up the cached fact and propagates it down the
     * network. Note there's going to be only 1 ResultsetFact for a given EqHashIndex.
     *
     * @param factInstance
     * @param engine
     */
    public void retractLeft(Index linx, Rete engine, WorkingMemory mem) throws RetractException {
        // Get the Left memory, which is a Map
        Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
        // Create the EqHashIndex
        EqHashIndex eqIndex =
                NodeUtils.cubeKey(
                        this.binds, this.filters.keys(this.numericBindings), linx.getFacts());
        // Get the entries matching the EqHashIndex from the Map
        Map<?, ?> entries = (Map<?, ?>) leftmem.get(eqIndex);
        if (entries == null || entries.remove(linx) == null) {
            // a tuple this node never saw
            return;
        }
        // Get the CubeHashMemory for the right side
        CubeHashMemoryImpl rightmem = mem.getBetaRightMemory(this);
        // get Iterator for the cached ResultsetFact
        Iterator<?> itr = rightmem.iterator(eqIndex);
        if (itr != null) {
            while (itr.hasNext()) {
                propagateRetract(linx.add((Fact) itr.next()), engine, mem);
            }
        }
    }

    /**
     * Retract right removes all partial matches, since there's only going to be 1 instance of the
     * cube
     *
     * @param factInstance
     * @param engine
     */
    public void retractRight(Fact rfact, Rete engine, WorkingMemory mem) throws RetractException {
        CubeHashMemoryImpl rightmem = mem.getBetaRightMemory(this);
        Map<?, ?> leftmem = mem.getBetaLeftMemory(this);
        // every group's cached result is retracted with the group's tuples (the key is no longer
        // recoverable from the result fact alone, as it holds thresholds)
        for (Object key : new ArrayList<>(leftmem.keySet())) {
            EqHashIndex eqIndex = (EqHashIndex) key;
            Map<?, ?> partialMatches = (Map<?, ?>) leftmem.get(eqIndex);
            Iterator<?> cached = rightmem.iterator(eqIndex);
            if (partialMatches == null || cached == null) {
                continue;
            }
            while (cached.hasNext()) {
                Fact right = (Fact) cached.next();
                for (Object match : new ArrayList<>(partialMatches.values())) {
                    this.propagateRetract(((Index) match).add(right), engine, mem);
                }
            }
        }
        // the cached results go with the cube fact: a later assert queries the cube afresh
        // (they used to stay, stale, and a re-assert added a second result per group)
        rightmem.clear();
        this.cubeFact = null;
    }

    /**
     * Queries the cube for a tuple: the result with its measures, or null when no row is selected
     * or a measure's filter refuses it.
     */
    private ResultsetFact answer(Index linx, Cube cube, Rete engine, WorkingMemory mem) {
        ResultsetFact rsFact = cubeFact.createResultsetFact(engine);
        Object[] rows = queryCube(linx, cube, engine, mem, rsFact);
        if (rows.length == 0) {
            return null;
        }
        rsFact.setResultsetData(rows);
        this.executeMeasures(cube, engine, mem, rsFact);
        return this.filters.accepts(linx.getFacts(), rsFact, engine) ? rsFact : null;
    }

    @SuppressWarnings("unchecked")
    protected Object[] queryCube(
            Index linx, Cube c, Rete engine, WorkingMemory mem, ResultsetFact resultFact) {
        java.util.Set<Object> result = new java.util.HashSet<Object>();
        Map<Object, Object> firstResult = null;
        // execute query
        if (c.profileQuery()) {
            engine.getProfileStats().startCubeQuery();
        }

        if (this.binds.length > 0) {
            Binding b = this.binds[0];
            CubeDimension dimension = c.getDimensions()[b.getRightIndex()];
            // the raw value: the dimension normalizes it as it does its keys
            Object parameter = linx.getFacts()[b.leftrow].getSlotValue(b.leftIndex);
            resultFact.setSlotValue(b.rightIndex, parameter);
            firstResult = (Map<Object, Object>) dimension.getData(parameter, b.negated());
            if (firstResult != null && firstResult.size() > 0) {
                result.addAll((Collection<?>) firstResult.keySet());
            }
        } else {
            // no equality filter: the numeric filters below select from every row (the result
            // used to start, and stay, empty)
            result.addAll(c.allData());
        }

        // we find the intersection of the all the results
        if (this.binds.length > 1 && result.size() > 0) {
            for (int idx = 1; idx < this.binds.length; idx++) {
                Binding b = this.binds[idx];
                CubeDimension dimension = c.getDimensions()[b.getRightIndex()];
                Object parameter = linx.getFacts()[b.leftrow].getSlotValue(b.leftIndex);
                resultFact.setSlotValue(b.rightIndex, parameter);
                Map<?, ?> data = null;
                data = (Map<?, ?>) dimension.getData(parameter, b.negated());
                // a filter nothing satisfies empties the result (it used to be skipped)
                if (data != null) {
                    result.retainAll(data.keySet());
                } else {
                    result.clear();
                }
            }
        }

        // iterate over the numeric bindings that evaluate >, <, >=, <=
        if (this.numericBindings != null && this.numericBindings.length > 0) {
            for (int idx = 0; idx < this.numericBindings.length; idx++) {
                Binding2 b = (Binding2) numericBindings[idx];
                CubeDimension dimension = c.getDimensions()[b.getRightIndex()];
                Object parameter = null;
                if (b.getQueryValue() != null) {
                    parameter = b.getQueryValue();
                } else {
                    parameter = linx.getFacts()[b.getLeftRow()].getSlotValue(b.getLeftIndex());
                }
                resultFact.setSlotValue(b.rightIndex, parameter);
                Map<?, ?> data = null;
                data = (Map<?, ?>) dimension.getData(parameter, b.getOperator());
                if (data != null) {
                    result.retainAll(data.keySet());
                } else {
                    result.clear();
                }
            }
        }
        this.filters.select(result, c, linx.getFacts(), resultFact, engine);
        if (c.profileQuery()) {
            engine.getProfileStats().endCubeQuery();
        }
        Object[] resultArray = new Object[result.size()];
        return result.toArray(resultArray);
    }

    /**
     * Method iterates over the measures and executes each one.
     *
     * @param linx
     * @param c
     * @param engine
     * @param mem
     * @param resultFact
     */
    protected void executeMeasures(
            Cube c, Rete engine, WorkingMemory mem, ResultsetFact resultFact) {
        if (this.measureBindings != null && this.measureBindings.length > 0) {
            for (int idx = 0; idx < this.measureBindings.length; idx++) {
                CubeBinding cbinding = this.measureBindings[idx];
                int measureIndex = cbinding.getRightIndex();
                Defmeasure defmeasure = (Defmeasure) cubeFact.getSlotValue(measureIndex);
                Measure msr = defmeasure.getMeasure();
                BigDecimal calculatedValue = null;
                if (msr instanceof AggregateMeasure aggrMsr) {
                    calculatedValue =
                            aggrMsr.calculate(engine, c, resultFact.getResultsetData(), cbinding);
                    resultFact.setSlotValue(cbinding.rightIndex, calculatedValue);
                }
            }
        }
    }

    /**
     * Method will use the right binding to perform the evaluation of the join. Since we are
     * building joins similar to how CLIPS and other rule engines handle it, it means 95% of the
     * time the right fact list only has 1 fact.
     *
     * @param leftlist
     * @param right
     * @return
     */
    public boolean evaluate(Fact[] leftlist, Fact right) {
        boolean eval = true;
        // we iterate over the binds and evaluate the facts
        for (int idx = 0; idx < this.binds.length; idx++) {
            // we got the binding
            Binding bnd = binds[idx];
            eval = bnd.evaluate(leftlist, right);
            if (!eval) {
                break;
            }
        }
        return eval;
    }

    /** Basic implementation will return string format of the betaNode */
    public String toString() {
        StringBuilder buf = new StringBuilder();
        for (int idx = 0; idx < this.binds.length; idx++) {
            if (idx > 0) {
                buf.append(" && ");
            }
            buf.append(this.binds[idx].toBindString());
        }
        return buf.toString();
    }

    /** returns the node named + node id and the bindings in a string format */
    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        buf.append("CubeQueryBNode-" + this.nodeID + "> ");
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
