/*
 * Copyright 2002-2010 Peter Lin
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
package org.morendo.rete.query;

import org.morendo.rete.BaseNode;
import org.morendo.rete.Binding;
import org.morendo.rete.Binding2;
import org.morendo.rete.Cube;
import org.morendo.rete.CubeBinding;
import org.morendo.rete.CubeDimension;
import org.morendo.rete.CubeFact;
import org.morendo.rete.CubeFilters;
import org.morendo.rete.CubeHashMemoryImpl;
import org.morendo.rete.Defmeasure;
import org.morendo.rete.EqHashIndex;
import org.morendo.rete.Fact;
import org.morendo.rete.Index;
import org.morendo.rete.ResultsetFact;
import org.morendo.rete.Rete;
import org.morendo.rete.WorkingMemory;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.measures.AggregateMeasure;
import org.morendo.rete.measures.Measure;
import org.morendo.rete.util.NodeUtils;
import org.morendo.rule.Defquery;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Map;

/**
 * @author Peter Lin
 *     <p>HashedBetaNode indexes the right input to improve cross product performance.
 */
public class QueryCubeQueryJoin extends QueryBaseJoin {

    /** The cube fact of the current run, valid while the right memory is {@link #cubeMemory}. */
    private CubeFact cubeFact = null;

    private CubeHashMemoryImpl cubeMemory = null;

    private Binding[] numericBindings = null;
    private CubeBinding[] measureBindings = null;
    private CubeBinding[] dimensionBindings = null;
    private final CubeFilters filters;

    public QueryCubeQueryJoin(int id, CubeFilters filters) {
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
        Map<EqHashIndex, Map<?, ?>> leftmem = mem.getQueryBetaMemory(this);
        // first we create the hashIndex and put it in the left memory
        EqHashIndex eqIndex =
                NodeUtils.cubeKey(
                        this.binds, this.filters.keys(this.numericBindings), linx.getFacts());
        @SuppressWarnings("unchecked")
        Map<Index, Index> values = (Map<Index, Index>) leftmem.get(eqIndex);
        if (values == null) {
            values = engine.newMap();
            leftmem.put(eqIndex, values);
        }
        values.put(linx, linx);

        // if this run has seen the CubeFact proceed, otherwise do nothing: every run starts from
        // fresh memories, and the last run's cube fact used to answer the tuples a second time
        CubeHashMemoryImpl rightmem = mem.getQueryRightMemory(this);
        if (cubeFact != null && rightmem == this.cubeMemory) {
            // if the CubeFact has propagated down, we need to check for cached
            // value before querying the cube
            if (rightmem.count(eqIndex) > 0) {
                // cached version already exists, so just propagate
                Iterator<?> itr = rightmem.iterator(eqIndex);
                while (itr.hasNext()) {
                    Fact f = (Fact) itr.next();
                    this.propogateAssert(linx.add(f), engine, mem);
                }
            } else {
                Cube c = (Cube) cubeFact.getObjectInstance();
                ResultsetFact rsFact = answer(linx, c, engine, mem);
                if (rsFact != null) {
                    // cache the ResultsetFact
                    rightmem.addPartialMatch(eqIndex, rsFact, engine);
                    this.propogateAssert(linx.add(rsFact), engine, mem);
                }
            }
        }
    }

    /**
     * Since a Cube ia asserted when it is defined, it will always propagate down the network before
     * other facts. This means when the right input is triggered, we "might" not need to iterate
     * over the left memories. For now it will, but that's one thing we can optimize later on.
     *
     * @param factInstance
     * @param engine
     */
    public void assertRight(Fact rfact, Rete engine, WorkingMemory mem) throws AssertException {
        // first set the reference to CubeFact
        this.cubeFact = (CubeFact) rfact;
        CubeHashMemoryImpl rightmem = mem.getQueryRightMemory(this);
        this.cubeMemory = rightmem;

        // query the cube for the data
        Cube cube = (Cube) cubeFact.getObjectInstance();

        Map<?, ?> leftmem = mem.getQueryBetaMemory(this);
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
                        this.propogateAssert(linx.add(rsFact), engine, mem);
                    }
                }
                // every group is queried (a break here stopped after the first one)
            }
        }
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

    protected Object[] queryCube(
            Index linx, Cube c, Rete engine, WorkingMemory mem, ResultsetFact resultFact) {
        java.util.Set<Object> result = new java.util.HashSet<Object>();
        Map<?, ?> firstResult = null;
        // execute query
        if (c.profileQuery()) {
            engine.getProfileStats().startCubeQuery();
        }

        if (this.binds.length > 0) {
            Binding b = this.binds[0];
            CubeDimension dimension = c.getDimensions()[b.getRightIndex()];
            // the raw value, as the rule's node passes it: the dimension normalizes it as it
            // does its keys (its text never matched a number's key)
            Object parameter = linx.getFacts()[b.getLeftRow()].getSlotValue(b.getLeftIndex());
            resultFact.setSlotValue(b.getRightIndex(), parameter);
            firstResult = (Map<?, ?>) dimension.getData(parameter, b.negated());
            if (firstResult != null && firstResult.size() > 0) {
                result.addAll(firstResult.keySet());
            }
        } else {
            // no equality filter: the numeric filters below select from every row
            result.addAll(c.allData());
        }

        // we find the intersection of the all the results
        if (this.binds.length > 1 && result.size() > 0) {
            for (int idx = 1; idx < this.binds.length; idx++) {
                Binding b = this.binds[idx];
                CubeDimension dimension = c.getDimensions()[b.getRightIndex()];
                Object parameter = linx.getFacts()[b.getLeftRow()].getSlotValue(b.getLeftIndex());
                resultFact.setSlotValue(b.getRightIndex(), parameter);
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
                resultFact.setSlotValue(b.getRightIndex(), parameter);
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
                    resultFact.setSlotValue(cbinding.getRightIndex(), calculatedValue);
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

    public QueryCubeQueryJoin clone(Rete engine, Defquery query) {
        QueryCubeQueryJoin clone = new QueryCubeQueryJoin(engine.nextNodeId(), this.filters);

        clone.successorNodes = new BaseNode[this.successorNodes.length];
        for (int i = 0; i < this.successorNodes.length; i++) {
            if (this.successorNodes[i] instanceof QueryBaseAlpha) {
                clone.successorNodes[i] =
                        ((QueryBaseAlpha) this.successorNodes[i]).clone(engine, query);
            } else if (this.successorNodes[i] instanceof QueryBaseJoin) {
                clone.successorNodes[i] =
                        ((QueryBaseJoin) this.successorNodes[i]).clone(engine, query);
            } else if (this.successorNodes[i] instanceof QueryResultNode) {
                clone.successorNodes[i] =
                        ((QueryResultNode) this.successorNodes[i]).clone(engine, query);
            }
        }
        return clone;
    }
}
