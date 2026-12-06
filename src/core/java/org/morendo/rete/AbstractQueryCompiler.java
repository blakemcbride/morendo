/*
 * Copyright 2002-2008 Peter Lin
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
package org.morendo.rete;

import org.morendo.rete.query.QueryAlphaNode;
import org.morendo.rete.query.QueryAndAlphaNode;
import org.morendo.rete.query.QueryBaseAlpha;
import org.morendo.rete.query.QueryBaseAlphaCondition;
import org.morendo.rete.query.QueryFuncAlphaNode;
import org.morendo.rete.query.QueryObjTypeNode;
import org.morendo.rete.query.QueryOrAlphaNode;
import org.morendo.rete.query.QueryParameterNode;
import org.morendo.rule.*;

/**
 * The compilation of a pattern's constraints into alpha nodes, which is the same for a defquery and
 * a defgraphquery. (Each compiler had its own copy, and fixes reached only one of them.)
 */
public abstract class AbstractQueryCompiler implements QueryCompiler {

    public static final String FUNCTION_NOT_FOUND =
            Messages.getString("CompilerProperties.function.not.found"); // $NON-NLS-1$
    public static final String INVALID_FUNCTION =
            Messages.getString("CompilerProperties.invalid.function"); // $NON-NLS-1$

    protected final Rete engine;

    protected AbstractQueryCompiler(Rete engine) {
        this.engine = engine;
    }

    public Rete getEngine() {
        return engine;
    }

    /**
     * Checks the templates, slots and functions the query names; one that does not exist is
     * reported as for a rule. (An unknown template or slot was a NullPointerException, and the test
     * of an unknown function was left out, so the query answered too many rows.)
     */
    protected boolean validate(Query query) {
        TemplateValidation validation = new TemplateValidation(engine);
        if (validation.analyze(query) == Analysis.VALIDATION_PASSED) {
            QueryVariables.requireBound(query, ((Defquery) query)::isQueryParameter);
            return true;
        }
        String reason = validation.getErrors().getMessage();
        engine.writeMessage(
                "Query " + query.getName() + " was not added. " + reason, Constants.DEFAULT_OUTPUT);
        CompileEvent event = new CompileEvent(query, CompileEvent.Kind.INVALID_RULE);
        event.setMessage(query.getName() + " was not added: " + reason.strip());
        this.notifyListener(event);
        return false;
    }

    /** The node of the query being compiled that receives the template's facts. */
    public abstract QueryObjTypeNode findQueryObjTypeNode(Template template);

    public abstract void notifyListener(CompileEvent event);

    /**
     * method compiles a literalConstraint
     *
     * @param cnstr
     * @param templ
     * @param rule
     * @param current
     * @return
     */
    public QueryBaseAlpha compileConstraint(LiteralConstraint cnstr, Template templ, Query query) {
        QueryBaseAlphaCondition current = null;
        if (templ.getSlot(cnstr.getName()) != null) {
            Slot sl = (Slot) templ.getSlot(cnstr.getName()).clone();
            Object sval = ConversionUtils.convert(sl.getValueType(), cnstr.getValue());
            sl.value = sval;
            current = new QueryAlphaNode(engine.nextNodeId());

            current.setSlot(sl);
            // ~v is a test of inequality (the negation was never read)
            current.setOperator(cnstr.getNegated() ? Operator.NOTEQUAL : Operator.EQUAL);
            current.incrementUseCount();
            // we increment the node use count when when create a new
            // AlphaNode for the LiteralConstraint
            templ.getSlot(sl.getId()).incrementNodeCount();
        }
        return current;
    }

    /**
     * method compiles AndLiteralConstraint into alpha nodes
     *
     * @param cnstr
     * @param templ
     * @param rule
     * @param current
     * @return
     */
    public QueryBaseAlpha compileConstraint(
            AndLiteralConstraint cnstr, Template templ, Query query) {
        QueryBaseAlphaCondition current = null;
        if (templ.getSlot(cnstr.getName()) != null) {
            Slot2 sl = new Slot2(cnstr.getName());
            sl.setId(templ.getColumnIndex(cnstr.getName()));
            Object sval = cnstr.getValue();
            sl.setValue(sval);
            current = new QueryAndAlphaNode(engine.nextNodeId());

            current.setSlot(sl);
            current.incrementUseCount();
            // we increment the node use count when when create a new
            // AlphaNode for the LiteralConstraint
            templ.getSlot(sl.getId()).incrementNodeCount();
        }
        return current;
    }

    /**
     * method compiles OrLiteralConstraint into alpha nodes
     *
     * @param cnstr
     * @param templ
     * @param rule
     * @param current
     * @return
     */
    public QueryBaseAlpha compileConstraint(
            OrLiteralConstraint cnstr, Template templ, Query query) {
        QueryBaseAlphaCondition current = null;
        if (templ.getSlot(cnstr.getName()) != null) {
            Slot2 sl = new Slot2(cnstr.getName());
            sl.setId(templ.getColumnIndex(cnstr.getName()));
            Object sval = cnstr.getValue();
            sl.setValue(sval);
            current = new QueryOrAlphaNode(engine.nextNodeId());

            current.setSlot(sl);
            current.incrementUseCount();
            // we increment the node use count when when create a new
            // AlphaNode for the LiteralConstraint
            templ.getSlot(sl.getId()).incrementNodeCount();
        }
        return current;
    }

    /**
     * method creates Bindings from the bound constraint and adds them to the Rule.
     *
     * @param cnstr
     * @param templ
     * @param rule
     * @param position
     * @return
     */
    public QueryBaseAlpha compileConstraint(
            BoundConstraint cnstr, Template templ, Query query, int position) {
        QueryBaseAlphaCondition current = null;
        boolean parameter = ((Defquery) query).isQueryParameter(cnstr.getVariableName());
        // a parameter is a value given to the query, never a pattern's variable: recorded as
        // bound here, a later pattern's expression read it from this pattern's row
        if (!parameter && query.getBinding(cnstr.getVariableName()) == null) {
            // if the HashMap doesn't already contain the binding, we create
            // a new one
            if (cnstr.getIsObjectBinding()) {
                Binding bind = new Binding();
                bind.setVarName(cnstr.getVariableName());
                bind.setLeftRow(position);
                bind.setLeftIndex(-1);
                bind.setIsObjectVar(true);
                query.addBinding(cnstr.getVariableName(), bind);
            } else {
                Binding bind = new Binding();
                bind.setVarName(cnstr.getVariableName());
                bind.setLeftRow(position);
                bind.setLeftIndex(templ.getSlot(cnstr.getName()).getId());
                bind.setRowDeclared(position);
                cnstr.setFirstDeclaration(true);
                query.addBinding(cnstr.getVariableName(), bind);
            }
        }
        if (parameter) {
            // a declared parameter: the node filters on the value given to run-query.
            // Any other variable is a plain binding, resolved by the joins as in a rule.
            QueryParameterNode qpn = new QueryParameterNode(engine.nextNodeId());
            qpn.setParameterName(cnstr.getVariableName());
            // a copy: setting the parameter value must not change the template's default
            Slot slot = (Slot) templ.getSlot(cnstr.getName()).clone();
            qpn.setSlot(slot);
            // ~?p filters out the value (the negation was never read: it was tested as equal)
            qpn.setOperator(cnstr.getNegated() ? Operator.NOTEQUAL : Operator.EQUAL);
            ((Defquery) query).addQueryParameterNode(qpn);
            current = qpn;
        }
        return current;
    }

    /**
     * A predicate on a slot: an alpha node, or no node when it relates this pattern to an earlier
     * one, which the join evaluates.
     */
    public QueryBaseAlpha compileConstraint(
            PredicateConstraint cnstr, Template templ, Query query, int position) {
        QueryBaseAlphaCondition current = null;

        if (cnstr.isPredicateJoin()) {
            // the predicate relates this pattern to an earlier one: it is evaluated by the
            // join (see getBindings), not by an alpha node
            bindVariable(cnstr, templ, query, position);
            return null;
        }
        // Queries are different than rules in that the value will be
        // set when the query is executed.

        if (ConversionUtils.isPredicateOperatorCode(cnstr.getFunctionName())
                && cnstr.isSimpleOperator()) {
            // the slot's variable against a literal, (> ?x 5): an operator node holding the
            // value (every parameter used to be cast to a variable)
            Operator oprCode = ConversionUtils.getOperatorCode(cnstr.getFunctionName());
            if (cnstr.reverseOperator()) {
                oprCode = ConversionUtils.getOppositeOperatorCode(oprCode);
            }
            Slot sl = (Slot) templ.getSlot(cnstr.getName()).clone();
            sl.value = ConversionUtils.convert(sl.getValueType(), cnstr.getValue());
            QueryAlphaNode node = new QueryAlphaNode(engine.nextNodeId());
            node.setSlot(sl);
            node.setOperator(oprCode);
            node.incrementUseCount();
            current = node;
        } else {
            Function f = engine.findFunction(cnstr.getFunctionName());
            if (f != null) {
                // any function may test the slot (CLIPS truth), as in a rule
                Parameter[] parameters = new Parameter[cnstr.getParameters().size()];
                parameters = cnstr.getParameters().toArray(parameters);
                // configure the parameters
                compileParameters(parameters, cnstr, engine, templ, query);
                // a copy: the query sets its value, which changed the template's default
                Slot pslot = (Slot) templ.getSlot(cnstr.getName()).clone();

                QueryFuncAlphaNode node =
                        new QueryFuncAlphaNode(engine.nextNodeId(), f, parameters, pslot);
                node.incrementUseCount();
                node.setParameterName(cnstr.getVariableName());
                ((Defquery) query).addQueryFuncNode(node);
                current = node;
            } else {
                // we need to notify listeners the function wasn't found
                CompileEvent ce = new CompileEvent(this, CompileEvent.Kind.FUNCTION_NOT_FOUND);
                ce.setMessage(FUNCTION_NOT_FOUND + " " + cnstr.getFunctionName());
                this.notifyListener(ce);
            }
        }

        bindVariable(cnstr, templ, query, position);
        return current;
    }

    /**
     * Binds a predicate's own variable to its slot, unless an earlier pattern bound it or it is a
     * parameter of the query.
     */
    static void bindVariable(PredicateConstraint cnstr, Template templ, Query query, int position) {
        String name = cnstr.getVariableName();
        if (query.getBinding(name) == null && !((Defquery) query).isQueryParameter(name)) {
            Binding bind = new Binding();
            bind.setVarName(name);
            bind.setLeftRow(position);
            bind.setLeftIndex(templ.getSlot(cnstr.getName()).getId());
            bind.setRowDeclared(position);
            query.addBinding(name, bind);
        }
    }

    public void compileParameters(
            Parameter[] parameters,
            PredicateConstraint constraint,
            Rete engine,
            Template template,
            Query query) {
        for (int px = 0; px < parameters.length; px++) {
            if (parameters[px] instanceof FunctionParam2 fp) {
                fp.configure(engine, query);
            }
        }
        constraint.bindOwnVariable(parameters, template.getSlot(constraint.getName()).getId());
        constraint.bindLocalVariables(parameters);
    }
}
