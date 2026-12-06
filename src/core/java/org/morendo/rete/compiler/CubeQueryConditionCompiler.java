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
package org.morendo.rete.compiler;

import org.morendo.rete.BaseAlpha;
import org.morendo.rete.BaseJoin;
import org.morendo.rete.Binding;
import org.morendo.rete.Binding2;
import org.morendo.rete.BoundParam;
import org.morendo.rete.ConversionUtils;
import org.morendo.rete.Cube;
import org.morendo.rete.CubeBinding;
import org.morendo.rete.CubeDimension;
import org.morendo.rete.CubeFilters;
import org.morendo.rete.CubeQueryBNode;
import org.morendo.rete.CubeTemplate;
import org.morendo.rete.DefaultQueryCompiler;
import org.morendo.rete.DefaultRuleCompiler;
import org.morendo.rete.DimensionSlot;
import org.morendo.rete.FunctionParam2;
import org.morendo.rete.GraphQueryCompiler;
import org.morendo.rete.Operator;
import org.morendo.rete.Parameter;
import org.morendo.rete.QueryCompiler;
import org.morendo.rete.Rete;
import org.morendo.rete.RuleCompiler;
import org.morendo.rete.Template;
import org.morendo.rete.ValueParam;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.query.QueryBaseJoin;
import org.morendo.rete.query.QueryCubeQueryJoin;
import org.morendo.rule.BoundConstraint;
import org.morendo.rule.Condition;
import org.morendo.rule.Constraint;
import org.morendo.rule.CubeQueryCondition;
import org.morendo.rule.Defquery;
import org.morendo.rule.ObjectCondition;
import org.morendo.rule.PredicateConstraint;
import org.morendo.rule.Query;
import org.morendo.rule.Rule;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Peter Lin
 */
public class CubeQueryConditionCompiler extends AbstractConditionCompiler {

    public CubeQueryConditionCompiler(RuleCompiler ruleCompiler) {
        this.ruleCompiler = (DefaultRuleCompiler) ruleCompiler;
    }

    public CubeQueryConditionCompiler(QueryCompiler queryCompiler) {
        this.queryCompiler = (DefaultQueryCompiler) queryCompiler;
    }

    public CubeQueryConditionCompiler(GraphQueryCompiler queryCompiler) {
        this.graphCompiler = queryCompiler;
    }

    /** CubeQuery conditional elements will never have alpha nodes. The method is not implemented */
    public void compile(Condition condition, int position, Rule rule, boolean alphaMemory) {
        ObjectCondition cond = (ObjectCondition) condition;
        CubeTemplate templ = (CubeTemplate) cond.getTemplate();
        // a comparison of a variable an earlier pattern bound keeps the equality, as elsewhere
        ObjectConditionCompiler.addImpliedEqualities(cond, templ, rule::getBinding, name -> false);
        for (Constraint cnstr : cond.getConstraints()) {
            if (cnstr instanceof BoundConstraint bc) {
                ruleCompiler.compileConstraint(bc, templ, rule, position);
            } else if (cnstr instanceof PredicateConstraint pc
                    && rule.getBinding(pc.getVariableName()) == null) {
                rule.addBinding(pc.getVariableName(), slotBinding(pc, templ, position));
            }
        }
    }

    public void compile(Condition condition, int position, Query query) {
        ObjectCondition cond = (ObjectCondition) condition;
        CubeTemplate templ = (CubeTemplate) cond.getTemplate();
        // a comparison of a variable an earlier pattern bound keeps the equality, as elsewhere
        java.util.function.Predicate<String> parameter =
                query instanceof Defquery dq ? dq::isQueryParameter : name -> false;
        ObjectConditionCompiler.addImpliedEqualities(cond, templ, query::getBinding, parameter);
        for (Constraint cnstr : cond.getConstraints()) {
            if (cnstr instanceof BoundConstraint bc) {
                // a parameter is one of the filters (see filtersOf), not an alpha node
                if (!parameter.test(bc.getVariableName())) {
                    queryCompiler.compileConstraint(bc, templ, query, position);
                }
            } else if (cnstr instanceof PredicateConstraint pc
                    && !parameter.test(pc.getVariableName())
                    && query.getBinding(pc.getVariableName()) == null) {
                query.addBinding(pc.getVariableName(), slotBinding(pc, templ, position));
            }
        }
    }

    /**
     * Since there's never going to be an alpha node, we won't ever need to attach them.
     *
     * @param existing
     * @param alpha
     * @param cond
     */
    protected void attachAlphaNode(BaseAlpha existing, BaseAlpha alpha, Condition cond) {}

    public void compileFirstJoin(Condition condition, Rule rule) throws AssertException {}

    public void compileFirstJoin(Condition condition, Query query) throws AssertException {}

    /** method compiles ObjectConditions */
    public BaseJoin compileJoin(
            Condition condition, int position, Rule rule, Condition previousCond) {
        ArrayList<CubeBinding> dbindings = new ArrayList<>();
        ArrayList<CubeBinding> mbindings = new ArrayList<>();
        getCubeBindings(condition, rule, position, dbindings, mbindings);
        ObjectCondition oc = (ObjectCondition) condition;
        BaseJoin joinNode = null;
        // deal with the CE which is not NOT CE.
        if (!oc.getNegated()) {
            joinNode =
                    new CubeQueryBNode(
                            ruleCompiler.getEngine().nextNodeId(),
                            filtersOf(
                                    condition,
                                    position,
                                    ruleCompiler.getEngine(),
                                    rule::getBinding,
                                    name -> false,
                                    call ->
                                            configureNestedFunctionParam(
                                                    call, ruleCompiler.getEngine(), rule)));
        }
        // first set the bindings for the left input
        Binding[] binds = getLeftBindings(condition, rule, position);
        Binding[] nbinds = getNumericBindings(condition, rule, position);

        // now set the cube bindings
        CubeBinding[] dmnBindings = new CubeBinding[dbindings.size()];
        dmnBindings = dbindings.toArray(dmnBindings);
        CubeBinding[] msrBindings = new CubeBinding[mbindings.size()];
        msrBindings = mbindings.toArray(msrBindings);
        // set all the bindings
        joinNode.setBindings(binds);
        ((CubeQueryBNode) joinNode).setNumericBindings(nbinds);
        ((CubeQueryBNode) joinNode).setDimensionBindings(dmnBindings);
        ((CubeQueryBNode) joinNode).setMeasureBindings(msrBindings);
        return joinNode;
    }

    public QueryBaseJoin compileJoin(
            Condition condition, int position, Query rule, Condition previousCond) {
        ArrayList<CubeBinding> dbindings = new ArrayList<>();
        ArrayList<CubeBinding> mbindings = new ArrayList<>();
        getCubeBindings(condition, rule, position, dbindings, mbindings);
        ObjectCondition oc = (ObjectCondition) condition;
        QueryBaseJoin joinNode = null;
        java.util.function.Predicate<String> parameter =
                rule instanceof Defquery dq ? dq::isQueryParameter : name -> false;
        // deal with the CE which is not NOT CE.
        if (!oc.getNegated()) {
            joinNode =
                    new QueryCubeQueryJoin(
                            queryCompiler.getEngine().nextNodeId(),
                            filtersOf(
                                    condition,
                                    position,
                                    queryCompiler.getEngine(),
                                    rule::getBinding,
                                    parameter,
                                    call ->
                                            configureNestedFunctionParam(
                                                    call, queryCompiler.getEngine(), rule)));
        }
        // first set the bindings for the left input
        Binding[] binds = getLeftBindings(condition, rule, position);
        Binding[] nbinds = getNumericBindings(condition, rule, position);

        // now set the cube bindings
        CubeBinding[] dmnBindings = new CubeBinding[dbindings.size()];
        dmnBindings = dbindings.toArray(dmnBindings);
        CubeBinding[] msrBindings = new CubeBinding[mbindings.size()];
        msrBindings = mbindings.toArray(msrBindings);
        // set all the bindings
        joinNode.setBindings(binds);
        ((QueryCubeQueryJoin) joinNode).setNumericBindings(nbinds);
        ((QueryCubeQueryJoin) joinNode).setDimensionBindings(dmnBindings);
        ((QueryCubeQueryJoin) joinNode).setMeasureBindings(msrBindings);
        return joinNode;
    }

    /** The variable of a compared dimension reads the result: the value it was compared with. */
    private static Binding slotBinding(PredicateConstraint pc, Template templ, int position) {
        Binding bind = new Binding();
        bind.setVarName(pc.getVariableName());
        bind.setLeftRow(position);
        bind.setLeftIndex(templ.getColumnIndex(pc.getName()));
        bind.setRowDeclared(position);
        return bind;
    }

    /**
     * The dimensions compared with a literal or a variable of an earlier pattern, which the
     * dimension's index answers. (A slot's second comparison used to repeat the first one's value.)
     */
    private static Binding[] comparisons(
            CubeQueryCondition condition, java.util.function.Function<String, Binding> bindings) {
        Template templ = condition.getTemplate();
        List<Binding> list = new ArrayList<>();
        for (Object constraint : condition.getQueryConstraints()) {
            if (constraint instanceof PredicateConstraint pc && isComparison(pc, templ, bindings)) {
                boolean ownFirst = isOwn(pc.getParameters().get(0), pc);
                Operator operator = operatorOf(pc);
                Binding2 bind =
                        new Binding2(
                                ownFirst
                                        ? operator
                                        : ConversionUtils.getOppositeOperatorCode(operator));
                bind.setVarName(pc.getVariableName());
                bind.setRightIndex(templ.getColumnIndex(pc.getName()));
                if (pc.getParameters().get(ownFirst ? 1 : 0) instanceof BoundParam other) {
                    Binding source = bindings.apply(other.getVariableName());
                    bind.setLeftRow(source.getLeftRow());
                    bind.setLeftIndex(source.getLeftIndex());
                } else {
                    bind.setQueryValue(pc.getValue());
                }
                templ.incrementColumnUseCount(pc.getName());
                list.add(bind);
                ((DimensionSlot) templ.getSlot(pc.getName())).getDimension().setAutoIndex(true);
            }
        }
        return list.toArray(new Binding[0]);
    }

    /**
     * Whether the predicate compares a dimension with one literal or one variable of an earlier
     * pattern; any other one is called for every row (see {@link CubeFilters}).
     */
    private static boolean isComparison(
            PredicateConstraint pc,
            Template templ,
            java.util.function.Function<String, Binding> bindings) {
        List<?> params = pc.getParameters();
        if (!(templ.getSlot(pc.getName()) instanceof DimensionSlot)
                || operatorOf(pc) == Operator.USERDEFINED
                || params.size() != 2
                || isOwn(params.get(0), pc) == isOwn(params.get(1), pc)) {
            return false;
        }
        Object other = params.get(isOwn(params.get(0), pc) ? 1 : 0);
        return other instanceof BoundParam bp
                ? bindings.apply(bp.getVariableName()) != null
                : other instanceof ValueParam && pc.getValue() != null;
    }

    private static boolean isOwn(Object param, PredicateConstraint pc) {
        return param instanceof BoundParam bp && bp.getVariableName().equals(pc.getVariableName());
    }

    /** The comparison a predicate makes; eq and neq compare as a pattern's literals do. */
    private static Operator operatorOf(PredicateConstraint pc) {
        return switch (pc.getFunctionName()) {
            case "eq" -> Operator.EQUAL;
            case "neq" -> Operator.NOTEQUAL;
            default -> ConversionUtils.getOperatorCode(pc.getFunctionName());
        };
    }

    /**
     * The filters of the condition no index answers: the literals, and the predicates other than a
     * comparison, whose variables are pointed at the tuple and, for the slot's own, at the result.
     */
    private static CubeFilters filtersOf(
            Condition condition,
            int position,
            Rete engine,
            java.util.function.Function<String, Binding> bindings,
            java.util.function.Predicate<String> parameter,
            java.util.function.Consumer<FunctionParam2> configure) {
        CubeQueryCondition cubeQuery = (CubeQueryCondition) condition;
        Template templ = cubeQuery.getTemplate();
        CubeFilters filters =
                new CubeFilters(cubeQuery, engine.getCube(cubeQuery.getTemplateName()), engine);
        for (Object constraint : cubeQuery.getQueryConstraints()) {
            if (constraint instanceof BoundConstraint bc && parameter.test(bc.getVariableName())) {
                filters.addParameter(
                        templ.getColumnIndex(bc.getName()),
                        bc.getVariableName(),
                        bc.getNegated(),
                        templ.getSlot(bc.getName()) instanceof DimensionSlot);
            }
            if (!(constraint instanceof PredicateConstraint pc)
                    || isComparison(pc, templ, bindings)) {
                continue;
            }
            List<Binding> tuple = new ArrayList<>();
            for (String name : pc.otherVariables()) {
                Binding source = bindings.apply(name);
                if (source != null && source.getLeftRow() < position) {
                    tuple.add(source);
                } else if (!parameter.test(name)) {
                    throw new IllegalArgumentException(
                            "cubequery "
                                    + cubeQuery.getTemplateName()
                                    + ": ?"
                                    + name
                                    + " is not bound by an earlier pattern");
                }
            }
            Parameter[] params = pc.getParameters().toArray(new Parameter[0]);
            for (Parameter param : params) {
                if (param instanceof FunctionParam2 nested) {
                    configure.accept(nested);
                } else if (param instanceof BoundParam bp
                        && bindings.apply(bp.getVariableName()) != null) {
                    Binding source = bindings.apply(bp.getVariableName());
                    bp.setRow(source.getLeftRow());
                    bp.setColumn(source.getLeftIndex());
                }
            }
            int column = templ.getColumnIndex(pc.getName());
            pc.bindOwnVariable(params, position, column);
            Binding2 call = new Binding2(Operator.EQUAL);
            call.setFunction(engine.findFunction(pc.getFunctionName()));
            call.setParams(params);
            call.setRightIndex(column);
            templ.incrementColumnUseCount(pc.getName());
            filters.addCall(call, templ.getSlot(pc.getName()) instanceof DimensionSlot, tuple);
        }
        return filters;
    }

    /** A literal or predicate on a measure needs the measure calculated, as a variable does. */
    private static void addFilteredMeasure(Constraint c, Cube cube, List<CubeBinding> measures) {
        if ((CubeFilters.isLiteral(c) || c instanceof PredicateConstraint)
                && cube.getDimension(c.getName()) == null) {
            CubeBinding measure = cube.getBindingBySlot(c.getName());
            if (!measures.contains(measure)) {
                measures.add(measure);
            }
        }
    }

    @Override
    ObjectCondition getObjectCondition(Condition condition) {
        return (ObjectCondition) condition;
    }

    /**
     * A rule that uses a Cube will always have 2 or more Conditions. this method is not
     * implemented, since it does not apply
     */
    public void compileSingleCE(Rule rule) throws AssertException {}

    /**
     * A rule that uses a Cube will always have 2 or more Conditions. this method is not
     * implemented, since it does not apply
     */
    public void compileSingleCE(Query query) throws AssertException {}

    public Binding[] getLeftBindings(Condition condition, Rule rule, int position) {
        CubeQueryCondition cqcond = (CubeQueryCondition) getObjectCondition(condition);
        List<?> Constraints = cqcond.getQueryConstraints();
        Template tmpl = cqcond.getTemplate();
        ArrayList<Binding> bindlist = new ArrayList<>();
        for (int idz = 0; idz < Constraints.size(); idz++) {
            Object cst = Constraints.get(idz);
            if (cst instanceof BoundConstraint bc) {
                Binding cpy = rule.copyBinding(bc.getVariableName());
                if (cpy != null) {
                    if (cpy.getLeftRow() >= position) {
                        break;
                    } else {
                        bindlist.add(cpy);
                        int rinx = tmpl.getColumnIndex(bc.getName());
                        // we increment the count to make sure the
                        // template isn't removed if it is being used
                        tmpl.incrementColumnUseCount(bc.getName());
                        cpy.setRightIndex(rinx);
                        cpy.setNegated(bc.getNegated());
                        if (bc.getNegated()) {
                            cqcond.setHasNotEqual(true);
                        }
                    }
                }
            }
        }
        Binding[] binds = new Binding[bindlist.size()];
        binds = bindlist.toArray(binds);
        return binds;
    }

    public Binding[] getLeftBindings(Condition condition, Query query, int position) {
        CubeQueryCondition cqcond = (CubeQueryCondition) getObjectCondition(condition);
        List<?> Constraints = cqcond.getQueryConstraints();
        Template tmpl = cqcond.getTemplate();
        ArrayList<Binding> bindlist = new ArrayList<>();
        for (int idz = 0; idz < Constraints.size(); idz++) {
            Object cst = Constraints.get(idz);
            if (cst instanceof BoundConstraint bc) {
                Binding cpy = query.copyBinding(bc.getVariableName());
                if (cpy != null) {
                    if (cpy.getLeftRow() >= position) {
                        break;
                    } else {
                        bindlist.add(cpy);
                        int rinx = tmpl.getColumnIndex(bc.getName());
                        // we increment the count to make sure the
                        // template isn't removed if it is being used
                        tmpl.incrementColumnUseCount(bc.getName());
                        cpy.setRightIndex(rinx);
                        cpy.setNegated(bc.getNegated());
                        if (bc.getNegated()) {
                            cqcond.setHasNotEqual(true);
                        }
                    }
                }
            }
        }
        Binding[] binds = new Binding[bindlist.size()];
        binds = bindlist.toArray(binds);
        return binds;
    }

    public Binding[] getNumericBindings(Condition condition, Rule rule, int position) {
        return comparisons((CubeQueryCondition) condition, rule::getBinding);
    }

    public Binding[] getNumericBindings(Condition condition, Query query, int position) {
        return comparisons((CubeQueryCondition) condition, query::getBinding);
    }

    public void getCubeBindings(
            Condition condition,
            Rule rule,
            int position,
            ArrayList<CubeBinding> dimensionBinding,
            ArrayList<CubeBinding> measureBinding) {
        CubeQueryCondition cqcondition = (CubeQueryCondition) condition;
        Cube cube = this.ruleCompiler.getEngine().getCube(cqcondition.getTemplateName());
        Constraint[] constraints = cqcondition.getConstraints();
        for (int idx = 0; idx < constraints.length; idx++) {
            addFilteredMeasure(constraints[idx], cube, measureBinding);
            if (constraints[idx] instanceof BoundConstraint) {
                BoundConstraint bc = (BoundConstraint) constraints[idx];
                CubeDimension dimen = cube.getDimension(bc.getName());
                if (dimen != null) {
                    CubeBinding cbind = (CubeBinding) dimen.getBinding();
                    if (cbind.isMeasure()) {
                        measureBinding.add(cbind);
                    } else {
                        dimensionBinding.add(cbind);
                        // we set the auto index to true
                        CubeDimension dimension = cube.getDimension(bc.getName());
                        if (dimension != null) {
                            dimension.setAutoIndex(true);
                        }
                    }
                } else if (bc.getIsObjectBinding()) {
                    // we ignore it, since object bindings are neither dimensions or measures
                } else {
                    // it's a measure
                    CubeBinding cbind = cube.getBindingBySlot(bc.getName());
                    measureBinding.add(cbind);
                }
            }
        }
    }

    public void getCubeBindings(
            Condition condition,
            Query query,
            int position,
            ArrayList<CubeBinding> dimensionBinding,
            ArrayList<CubeBinding> measureBinding) {
        CubeQueryCondition cqcondition = (CubeQueryCondition) condition;
        Cube cube = this.queryCompiler.getEngine().getCube(cqcondition.getTemplateName());
        Constraint[] constraints = cqcondition.getConstraints();
        for (int idx = 0; idx < constraints.length; idx++) {
            addFilteredMeasure(constraints[idx], cube, measureBinding);
            if (constraints[idx] instanceof BoundConstraint) {
                BoundConstraint bc = (BoundConstraint) constraints[idx];
                CubeDimension dimen = cube.getDimension(bc.getName());
                if (dimen != null) {
                    CubeBinding cbind = (CubeBinding) dimen.getBinding();
                    if (cbind.isMeasure()) {
                        measureBinding.add(cbind);
                    } else {
                        dimensionBinding.add(cbind);
                        // we set the auto index to true
                        CubeDimension dimension = cube.getDimension(bc.getName());
                        if (dimension != null) {
                            dimension.setAutoIndex(true);
                        }
                    }
                } else {
                    // it's a measure
                    CubeBinding cbind = cube.getBindingBySlot(bc.getName());
                    measureBinding.add(cbind);
                }
            }
        }
    }
}
