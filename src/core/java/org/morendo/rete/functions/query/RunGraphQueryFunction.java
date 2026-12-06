package org.morendo.rete.functions.query;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Deffact;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;
import org.morendo.rule.GraphQuery;

import java.util.ArrayList;
import java.util.List;

/**
 * Running a graphQuery is different than a regular query in a couple of ways. The first is the
 * graph data isn't added to the main engine working memory. Second is the query can return either a
 * list of nodes or edges.
 *
 * @author peter
 */
public class RunGraphQueryFunction implements Function {

    /** */
    public static final String RUN_QUERY = "run-graph-query";

    public RunGraphQueryFunction() {}

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        DefaultReturnVector ret = new DefaultReturnVector();
        List<?> results = new ArrayList<>();
        if (params.length > 0) {
            if (params.length < 2) {
                throw new IllegalArgumentException(
                        "run-graph-query takes the graph, the query's name and its values");
            }
            // the graph is any value, a variable's or that of a nested (load-graph ...)
            Object data = params[0].getValue(engine, ValueType.OBJECT);
            if (!(data instanceof Deffact[] facts)) {
                throw new IllegalArgumentException(
                        "run-graph-query: the first argument is not a graph of load-graph");
            }
            String name = String.valueOf(params[1].getValue(engine, ValueType.STRING));
            GraphQuery query = engine.getGraphQuery(name);
            if (query == null) {
                throw new IllegalArgumentException("run-graph-query: no graph query named " + name);
            }
            Parameter[] queryParams = new Parameter[params.length - 2];
            System.arraycopy(params, 2, queryParams, 0, queryParams.length);
            query.setGraphData(facts);
            results = query.executeQuery(engine, engine.getWorkingMemory(), queryParams);
        }
        DefaultReturnValue rv = new DefaultReturnValue(ValueType.OBJECT, results);
        ret.addReturnValue(rv);
        return ret;
    }

    public String getName() {
        return RUN_QUERY;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {String[].class};
    }

    public ValueType getReturnType() {
        return ValueType.OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(run-graph-query <graph data> <query name> <parametes>)";
    }
}
