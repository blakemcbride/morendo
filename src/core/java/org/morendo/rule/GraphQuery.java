/*
 * Copyright 2002-2010 Jamocha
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
package org.morendo.rule;

import org.morendo.rete.Fact;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.WorkingMemory;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.query.QueryBaseAlpha;
import org.morendo.rete.query.QueryBaseJoin;
import org.morendo.rete.query.QueryResultNode;

import java.util.List;

/**
 * @author Peter Lin
 */
public class GraphQuery extends Defquery {

    /** */
    private Fact[] graphData = null;

    /** */
    public GraphQuery() {
        super();
    }

    public GraphQuery(String name) {
        this();
        this.name = name;
    }

    public void setGraphData(Fact[] data) {
        this.graphData = data;
    }

    public void clearGraphData() {
        this.graphData = null;
    }

    @Override
    public void setWatch(boolean watch) {
        this.watch = watch;
        for (int i = 0; i < this.joins.size(); i++) {
            QueryBaseJoin join = this.joins.get(i);
            join.setWatch(watch);
        }
        for (int i = 0; i < this.conditions.size(); i++) {
            Condition c = this.conditions.get(i);
            for (int n = 0; n < c.getNodes().size(); n++) {
                QueryBaseAlpha a = (QueryBaseAlpha) c.getNodes().get(n);
                a.setWatch(watch);
            }
        }
    }

    /** */
    @Override
    public List<?> executeQuery(Rete engine, WorkingMemory memory, Parameter[] parameters) {
        if (watch) {
            startTime = System.currentTimeMillis();
        }
        // a query runs on its own network every time: start from empty memories
        this.queryRoot.clearMemories(memory);
        if (this.resultNode != null) {
            this.resultNode.clear();
        }
        Object[] values = resolveParameters(engine, parameters);
        // the query is the scope while its network runs, so a predicate reads its parameters
        engine.pushScope(this);
        try {
            setParameterValues(values);
            // first assert the facts; each gets its id once (an id was used up on every run)
            for (int i = 0; i < this.graphData.length; i++) {
                Fact f = this.graphData[i];
                if (f.getFactId() <= 0) {
                    f.setFactId(engine);
                }
                this.queryRoot.assertObject(f, engine, memory);
            }
            // then the not joins, in definition order, as a defquery does (they never ran, so a
            // (not ...) answered nothing)
            for (int i = 0; i < this.notJoins.size(); i++) {
                ((org.morendo.rete.query.QueryBaseNot) this.notJoins.get(i))
                        .executeJoin(engine, memory);
            }
        } catch (AssertException e) {
        } finally {
            engine.popScope();
        }
        if (watch) {
            elapsedTime = System.currentTimeMillis() - startTime;
            engine.setQueryTime(this.name, this.elapsedTime);
        }
        return this.resultNode.getResults();
    }

    /** Each query should use a clone of the defquery. */
    public GraphQuery clone(Rete engine) {
        GraphQuery clone = new GraphQuery(this.name);
        clone.setQueryParameters(this.queryParameterNodeMap);
        clone.bindings = this.bindings;
        clone.comment = this.comment;
        clone.conditions = this.conditions;
        clone.name = this.name;
        clone.watch = this.watch;
        clone.queryRoot = this.queryRoot.clone(engine, clone);
        QueryBaseJoin last = (QueryBaseJoin) clone.getLastNode();
        clone.resultNode = (QueryResultNode) last.getSuccessorNodes()[0];
        return clone;
    }
}
