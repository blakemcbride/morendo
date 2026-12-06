/*
 * Copyright 2002-2010 Jamocha
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://jamocha.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.rete.compiler;

import org.morendo.rete.AbstractQueryCompiler;
import org.morendo.rete.BaseJoin;
import org.morendo.rete.BaseNode;
import org.morendo.rete.Binding;
import org.morendo.rete.Binding2;
import org.morendo.rete.BoundParam;
import org.morendo.rete.ConversionUtils;
import org.morendo.rete.DefaultQueryCompiler;
import org.morendo.rete.DefaultRuleCompiler;
import org.morendo.rete.Function;
import org.morendo.rete.FunctionParam2;
import org.morendo.rete.GraphQueryCompiler;
import org.morendo.rete.ObjectTypeNode;
import org.morendo.rete.Operator;
import org.morendo.rete.Parameter;
import org.morendo.rete.QueryCompiler;
import org.morendo.rete.Rete;
import org.morendo.rete.RuleCompiler;
import org.morendo.rete.Template;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.query.QueryBaseJoin;
import org.morendo.rete.query.QueryObjTypeNode;
import org.morendo.rete.query.QueryQuantifierJoin;
import org.morendo.rule.BoundConstraint;
import org.morendo.rule.Condition;
import org.morendo.rule.Constraint;
import org.morendo.rule.GraphQuery;
import org.morendo.rule.ObjectCondition;
import org.morendo.rule.PredicateConstraint;
import org.morendo.rule.Query;
import org.morendo.rule.Rule;

import java.util.List;

/**
 * @author HouZhanbin
 * @author Peter Lin Oct 16, 2007 2:22:07 PM
 */
public abstract class AbstractConditionCompiler implements ConditionCompiler {

    protected DefaultRuleCompiler ruleCompiler;
    protected DefaultQueryCompiler queryCompiler;
    protected GraphQueryCompiler graphCompiler;

    public final RuleCompiler getRuleCompiler() {
        return this.ruleCompiler;
    }

    public final QueryCompiler getQueryCompiler() {
        return this.queryCompiler;
    }

    /** The compiler of a query: a defgraphquery's or a defquery's. */
    final AbstractQueryCompiler compilerOf(Query query) {
        return query instanceof GraphQuery ? this.graphCompiler : this.queryCompiler;
    }

    public final GraphQueryCompiler getGraphCompiler() {
        return this.graphCompiler;
    }

    /**
     * The first step is to connect the exist join to the parent on the left side. The second step
     * is to connect it to the parent on the right. For the right side, if the objectCondition
     * doesn't have any nodes, we attach it to the objectType node.
     */
    /**
     * A query's exists, only or multiple as its first condition (or its only one): a quantifier
     * join with no left input, fed by the pattern's nodes or the template's node, which passes on
     * the matching fact as row 0. It is the condition's last node, and a deferred join of the
     * query, run after the facts are in.
     */
    final void compileFirstQuantifier(
            ObjectCondition cond, Query query, QueryQuantifierJoin.Kind kind)
            throws AssertException {
        Rete engine = queryCompiler.getEngine();
        QueryQuantifierJoin join = new QueryQuantifierJoin(engine.nextNodeId(), kind, true);
        BaseNode last = cond.getLastNode();
        if (last != null) {
            queryCompiler.attachJoinNode(last, join);
        } else {
            queryCompiler
                    .findQueryObjTypeNode(cond.getTemplate())
                    .addSuccessorNode(join, engine, engine.getWorkingMemory());
        }
        cond.addNode(join);
        query.addJoinNode(join);
    }

    /** A query's exists, only or multiple after its first condition. */
    final QueryBaseJoin compileQuantifierJoin(
            ObjectCondition cond, int position, Query query, QueryQuantifierJoin.Kind kind) {
        QueryQuantifierJoin join =
                new QueryQuantifierJoin(queryCompiler.getEngine().nextNodeId(), kind, false);
        join.setBindings(getBindings(cond, query, position));
        return join;
    }

    public final void connectJoinNode(
            Condition previousCondition,
            Condition condition,
            BaseJoin previousJoinNode,
            BaseJoin joinNode)
            throws AssertException {
        if (previousJoinNode != null) {
            ruleCompiler.attachJoinNode(previousJoinNode, joinNode);
        } else {
            ruleCompiler.attachJoinNode(previousCondition.getLastNode(), joinNode);
        }
        // next we have to add the ExistJoin for the right side, which should be either
        // an alphaNode or the objectTypeNode
        ObjectCondition oc = getObjectCondition(condition);
        ObjectTypeNode otn = ruleCompiler.findObjectTypeNode(oc.getTemplateName());

        if (oc.getNodes().size() > 0) {
            ruleCompiler.attachJoinNode(oc.getLastNode(), joinNode);
        } else {
            ruleCompiler.attachJoinNode(otn, joinNode);
        }
    }

    public final void connectJoinNode(
            Condition previousCondition,
            Condition condition,
            QueryBaseJoin previousJoinNode,
            QueryBaseJoin joinNode)
            throws AssertException {
        if (previousJoinNode != null) {
            queryCompiler.attachJoinNode(previousJoinNode, joinNode);
        } else {
            queryCompiler.attachJoinNode(previousCondition.getLastNode(), joinNode);
        }
        // next we have to add the ExistJoin for the right side, which should be either
        // an alphaNode or the objectTypeNode
        ObjectCondition oc = getObjectCondition(condition);
        Template template = queryCompiler.getEngine().findTemplate(oc.getTemplateName());
        QueryObjTypeNode qotn = queryCompiler.findQueryObjTypeNode(template);

        if (oc.getNodes().size() > 0) {
            queryCompiler.attachJoinNode(oc.getLastNode(), joinNode);
        } else {
            qotn.addSuccessorNode(
                    joinNode,
                    queryCompiler.getEngine(),
                    queryCompiler.getEngine().getWorkingMemory());
        }
    }

    public final void connectJoinNode(
            Condition previousCondition,
            Condition condition,
            QueryBaseJoin previousJoinNode,
            QueryBaseJoin joinNode,
            GraphQueryCompiler compiler)
            throws AssertException {
        if (previousJoinNode != null) {
            compiler.attachJoinNode(previousJoinNode, joinNode);
        } else {
            compiler.attachJoinNode(previousCondition.getLastNode(), joinNode);
        }
        // next we have to add the ExistJoin for the right side, which should be either
        // an alphaNode or the objectTypeNode
        ObjectCondition oc = getObjectCondition(condition);
        Template template = compiler.getEngine().findTemplate(oc.getTemplateName());
        QueryObjTypeNode qotn = compiler.findQueryObjTypeNode(template);

        if (oc.getNodes().size() > 0) {
            compiler.attachJoinNode(oc.getLastNode(), joinNode);
        } else {
            qotn.addSuccessorNode(
                    joinNode, compiler.getEngine(), compiler.getEngine().getWorkingMemory());
        }
    }

    abstract ObjectCondition getObjectCondition(Condition condition);

    /**
     * the paramList should be clean and other codes surrounding this method in subclass may be
     * removed into this method. Houzhanbin 10/16/2007
     *
     * @param condition
     * @param rule
     * @param Constraints
     * @param position
     * @param hasNotEqual
     * @param hasPredicateJoin
     * @return
     */
    final Binding[] getBindings(Condition condition, Rule rule, int position) {
        ObjectCondition oc = getObjectCondition(condition);
        List<?> Constraints = oc.getBindConstraints();
        Template tmpl = oc.getTemplate();
        Binding[] binds = new Binding[Constraints.size()];
        for (int idz = 0; idz < Constraints.size(); idz++) {
            Object cst = Constraints.get(idz);
            if (cst instanceof BoundConstraint bc) {
                Binding cpy = rule.copyBinding(bc.getVariableName());
                if (cpy == null || cpy.getLeftRow() >= position) {
                    // bound by this same pattern: an alpha node compares the two slots, and the
                    // pattern's other joins stay. A variable of a negated pattern has no binding
                    // on the rule at all (it is local to the pattern)
                    continue;
                } else {
                    binds[idz] = cpy;
                    int rinx = Constraint.columnOf(bc, tmpl);
                    // we increment the count to make sure the
                    // template isn't removed if it is being used
                    tmpl.incrementColumnUseCount(bc.getName());
                    binds[idz].setRightIndex(rinx);
                    binds[idz].setNegated(bc.getNegated());
                    if (bc.getNegated()) {
                        oc.setHasNotEqual(true);
                    }
                }
            } else if (cst instanceof PredicateConstraint pc) {
                if (pc.getValue() instanceof BoundParam) {
                    oc.setHasPredicateJoin(true);
                    BoundParam bpm = (BoundParam) pc.getValue();
                    String var = bpm.getVariableName();
                    Operator op = ConversionUtils.getOperatorCode(pc.getFunctionName());
                    // an operator between the slot's variable and one other variable is a plain
                    // comparison; anything else (a user function, three arguments, a literal or a
                    // global among them) calls the function with every argument
                    if (op != Operator.USERDEFINED && isTwoVariables(pc)) {
                        // if the first binding in the function is from the
                        // object type
                        // we reverse the operator
                        if (pc.getParameters().get(0) != bpm)
                            op = ConversionUtils.getOppositeOperatorCode(op);
                        binds[idz] = rule.copyPredicateBinding(var, op);
                        ((Binding2) binds[idz]).setRightVariable(pc.getVariableName());
                    } else {
                        Binding2 b2 = new Binding2(Operator.EQUAL);
                        binds[idz] = b2;
                        b2.setVarName(var);
                        b2.setFunction(ruleCompiler.getEngine().findFunction(pc.getFunctionName()));
                        Parameter[] params = new Parameter[pc.getParameters().size()];
                        params = pc.getParameters().toArray(params);
                        b2.setParams(params);
                        for (int px = 0; px < params.length; px++) {
                            if (params[px] instanceof FunctionParam2) {
                                configureNestedFunctionParam(
                                        (FunctionParam2) params[px],
                                        ruleCompiler.getEngine(),
                                        rule);
                            } else if (params[px] instanceof BoundParam) {
                                BoundParam bp = (BoundParam) params[px];
                                Binding binding = rule.getBinding(bp.getVariableName());
                                // a global has no binding: it is read when the join runs
                                if (binding != null) {
                                    bp.setRow(binding.getLeftRow());
                                    bp.setColumn(binding.getLeftIndex());
                                }
                            }
                        }
                        // the slot's own variable reads the right fact, appended to the tuple,
                        // and so do the other variables of its pattern
                        pc.bindOwnVariable(params, position, Constraint.columnOf(pc, tmpl));
                        pc.bindLocalVariables(params, position);
                        b2.setRightVariable(pc.getVariableName());
                    }
                    binds[idz].setPredJoin(true);
                    int rinx = Constraint.columnOf(pc, tmpl);
                    // we increment the count to make sure the
                    // template isn't removed if it is being used
                    tmpl.incrementColumnUseCount(pc.getName());
                    binds[idz].setRightIndex(rinx);
                } else if (pc.getFunctionName() != null) {
                    // this means there is a nested function
                    Binding2 bind2 = new Binding2(Operator.EQUAL);
                    binds[idz] = bind2;
                    Function f = ruleCompiler.getEngine().findFunction(pc.getFunctionName());
                    bind2.setFunction(f);
                    bind2.setPredJoin(true);
                    Parameter[] params = new Parameter[pc.getParameters().size()];
                    params = pc.getParameters().toArray(params);
                    bind2.setParams(params);
                    for (int px = 0; px < params.length; px++) {
                        if (params[px] instanceof FunctionParam2) {
                            configureNestedFunctionParam(
                                    (FunctionParam2) params[px], ruleCompiler.getEngine(), rule);
                        } else if (params[px] instanceof BoundParam bp) {
                            // a variable of an earlier pattern reads its row of the tuple; a
                            // global has no binding and is read when the join runs
                            Binding binding = rule.getBinding(bp.getVariableName());
                            if (binding != null) {
                                bp.setRow(binding.getLeftRow());
                                bp.setColumn(binding.getLeftIndex());
                            }
                        }
                    }
                    // the join evaluates with the right fact appended to the left tuple, so
                    // the slot's own variable reads that row
                    int rinx = Constraint.columnOf(pc, tmpl);
                    tmpl.incrementColumnUseCount(pc.getName());
                    pc.bindOwnVariable(params, position, rinx);
                    // the pattern's other variables too: in a negated pattern no rule binding
                    // reaches them (they were read as nil)
                    pc.bindLocalVariables(params, position);
                    bind2.setRightIndex(rinx);
                    bind2.setRightVariable(pc.getVariableName());
                }
            }
        }
        return java.util.Arrays.stream(binds)
                .filter(java.util.Objects::nonNull)
                .toArray(Binding[]::new);
    }

    /** A predicate of exactly two plain variables, (< ?v ?o). */
    private static boolean isTwoVariables(PredicateConstraint pc) {
        List<?> params = pc.getParameters();
        String own = pc.getVariableName();
        // one of the two must be the slot's own variable: (b (y ?y&:(> ?x ?z))) compares two
        // other variables, which only a call evaluates (it used to compare ?z with the slot)
        return params.size() == 2
                && params.get(0) instanceof BoundParam a
                && params.get(1) instanceof BoundParam b
                && !a.getVariableName().startsWith("*")
                && !b.getVariableName().startsWith("*")
                && own != null
                && (own.equals(a.getVariableName()) != own.equals(b.getVariableName()));
    }

    final Binding[] getBindings(Condition condition, Query query, int position) {
        ObjectCondition oc = getObjectCondition(condition);
        List<?> Constraints = oc.getBindConstraints();
        Template tmpl = oc.getTemplate();
        Binding[] binds = new Binding[Constraints.size()];
        for (int idz = 0; idz < Constraints.size(); idz++) {
            Object cst = Constraints.get(idz);
            if (cst instanceof BoundConstraint bc) {
                Binding cpy = query.copyBinding(bc.getVariableName());
                if (cpy == null || cpy.getLeftRow() >= position) {
                    // bound by this same pattern: not a join
                    continue;
                } else {
                    binds[idz] = cpy;
                    int rinx = Constraint.columnOf(bc, tmpl);
                    // we increment the count to make sure the
                    // template isn't removed if it is being used
                    tmpl.incrementColumnUseCount(bc.getName());
                    binds[idz].setRightIndex(rinx);
                    binds[idz].setNegated(bc.getNegated());
                    if (bc.getNegated()) {
                        oc.setHasNotEqual(true);
                    }
                }
            } else if (cst instanceof PredicateConstraint pc) {
                // as in a rule: an operator between the slot's variable and one other variable
                // is a plain comparison, anything else calls the function with the tuple and the
                // fact (three arguments or a literal compared the wrong values, and a nested
                // call's direct variables read no row)
                if (pc.getValue() instanceof BoundParam bpm) {
                    oc.setHasPredicateJoin(true);
                    String var = bpm.getVariableName();
                    Operator op = ConversionUtils.getOperatorCode(pc.getFunctionName());
                    if (op != Operator.USERDEFINED && isTwoVariables(pc)) {
                        // if the first binding in the function is from the object type we
                        // reverse the operator
                        if (pc.getParameters().get(0) != bpm)
                            op = ConversionUtils.getOppositeOperatorCode(op);
                        binds[idz] = query.copyPredicateBinding(var, op);
                        if (binds[idz] == null) {
                            continue;
                        }
                        ((Binding2) binds[idz]).setRightVariable(pc.getVariableName());
                    } else {
                        Binding2 b2 = new Binding2(Operator.EQUAL);
                        binds[idz] = b2;
                        b2.setVarName(var);
                        b2.setFunction(
                                compilerOf(query).getEngine().findFunction(pc.getFunctionName()));
                        Parameter[] params = callParameters(pc, query, position, tmpl);
                        b2.setParams(params);
                        b2.setRightVariable(pc.getVariableName());
                    }
                    binds[idz].setPredJoin(true);
                    int rinx = Constraint.columnOf(pc, tmpl);
                    // we increment the count to make sure the
                    // template isn't removed if it is being used
                    tmpl.incrementColumnUseCount(pc.getName());
                    binds[idz].setRightIndex(rinx);
                } else if (pc.getFunctionName() != null) {
                    // this means there is a nested function: a call, joined by calling it (a
                    // hashed join read the binding's row, -1)
                    oc.setHasPredicateJoin(true);
                    Binding2 bind2 = new Binding2(Operator.EQUAL);
                    binds[idz] = bind2;
                    Function f = compilerOf(query).getEngine().findFunction(pc.getFunctionName());
                    bind2.setFunction(f);
                    bind2.setPredJoin(true);
                    Parameter[] params = callParameters(pc, query, position, tmpl);
                    bind2.setParams(params);
                    int rinx = Constraint.columnOf(pc, tmpl);
                    tmpl.incrementColumnUseCount(pc.getName());
                    bind2.setRightIndex(rinx);
                    bind2.setRightVariable(pc.getVariableName());
                }
            }
        }
        return java.util.Arrays.stream(binds)
                .filter(java.util.Objects::nonNull)
                .toArray(Binding[]::new);
    }

    /**
     * The arguments of a query's predicate join: variables of earlier patterns read their rows of
     * the tuple, the slot's own variable and the pattern's other variables the fact appended to it,
     * nested calls are configured the same way.
     */
    private Parameter[] callParameters(
            PredicateConstraint pc, Query query, int position, Template tmpl) {
        Parameter[] params = pc.getParameters().toArray(new Parameter[0]);
        for (Parameter param : params) {
            if (param instanceof FunctionParam2 nested) {
                configureNestedFunctionParam(nested, compilerOf(query).getEngine(), query);
            } else if (param instanceof BoundParam bp) {
                // a global has no binding: it is read when the join runs
                Binding binding = query.getBinding(bp.getVariableName());
                if (binding != null) {
                    bp.setRow(binding.getLeftRow());
                    bp.setColumn(binding.getLeftIndex());
                }
            }
        }
        pc.bindOwnVariable(params, position, Constraint.columnOf(pc, tmpl));
        pc.bindLocalVariables(params, position);
        return params;
    }

    protected void configureNestedFunctionParam(
            FunctionParam2 functionParam, Rete engine, Rule util) {
        functionParam.configure(engine, util);
    }

    protected void configureNestedFunctionParam(
            FunctionParam2 functionParam, Rete engine, Query util) {
        functionParam.configure(engine, util);
    }
}
