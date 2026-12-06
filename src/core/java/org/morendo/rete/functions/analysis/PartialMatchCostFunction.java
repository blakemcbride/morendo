package org.morendo.rete.functions.analysis;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rule.Defrule;
import org.morendo.rule.Rule;
import org.morendo.rule.util.PartialMatchCalculation;

import java.util.List;

public class PartialMatchCostFunction implements Function {

    /** */
    public static final String PARTIAL_MATCH_COST = "partial-match-cost";

    private PartialMatchCalculation calculation = new PartialMatchCalculation();

    public PartialMatchCostFunction() {
        super();
    }

    /** The cost, a number; it was calculated and not given. A rule with an or has that of each. */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        if (params == null || params.length != 1) {
            throw new IllegalArgumentException(
                    PARTIAL_MATCH_COST + ": expected the name of a rule");
        }
        String name = String.valueOf(params[0].getValue(engine, ValueType.STRING));
        List<Rule> rules = engine.findRules(name);
        if (rules.isEmpty()) {
            throw new IllegalArgumentException(PARTIAL_MATCH_COST + ": no rule named " + name);
        }
        long cost = 0;
        for (Rule rule : rules) {
            long more = calculation.calculatePartialMatchCost(engine, (Defrule) rule);
            cost = cost > Long.MAX_VALUE - more ? Long.MAX_VALUE : cost + more;
        }
        DefaultReturnVector returnVector = new DefaultReturnVector();
        returnVector.addReturnValue(new DefaultReturnValue(ValueType.LONG_OBJECT, cost));
        return returnVector;
    }

    public String getName() {
        return PARTIAL_MATCH_COST;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class};
    }

    public ValueType getReturnType() {
        return ValueType.LONG_OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(partial-match-cost <rulename>)";
    }
}
