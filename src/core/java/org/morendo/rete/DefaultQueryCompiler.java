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

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.query.QueryAlphaNode;
import org.morendo.rete.query.QueryAndAlphaNode;
import org.morendo.rete.query.QueryBaseAlpha;
import org.morendo.rete.query.QueryBaseAlphaCondition;
import org.morendo.rete.query.QueryBaseJoin;
import org.morendo.rete.query.QueryFuncAlphaNode;
import org.morendo.rete.query.QueryIntraFactNode;
import org.morendo.rete.query.QueryLIANode;
import org.morendo.rete.query.QueryObjTypeNode;
import org.morendo.rete.query.QueryOrAlphaNode;
import org.morendo.rete.query.QueryParameterNode;
import org.morendo.rete.query.QueryResultNode;
import org.morendo.rete.query.QueryRootNode;
import org.morendo.rule.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * @author Peter Lin
 *     <p>DefaultRuleCompiler is a basic implementation. It does not handle logical patterns, or
 *     demorgan's theorem. Writing deeply nested logical statements is generally a bad idea and
 *     leads to complexity. One day it may be supported, but for now the recommendation is to write
 *     separate rules rather than having a NOTCE nest complex logical patterns
 */
public class DefaultQueryCompiler implements QueryCompiler {

    /** */
    private Rete engine = null;

    private Map<Template, QueryObjTypeNode> objectTypeNodesMap = null;

    private ArrayList<CompilerListener> listener = new ArrayList<>();
    protected boolean validate = true;
    protected TemplateValidation tval = null;

    public static final String FUNCTION_NOT_FOUND =
            Messages.getString("CompilerProperties.function.not.found"); // $NON-NLS-1$
    public static final String INVALID_FUNCTION =
            Messages.getString("CompilerProperties.invalid.function"); // $NON-NLS-1$

    protected Logger log = LogManager.getLogger(DefaultQueryCompiler.class);
    protected Defquery currentQuery = null;

    /**
     * The query compiler needs a reference to the Map containing all the ObjectTypeNodes
     *
     * @param engine
     * @param inputNodes
     */
    public DefaultQueryCompiler(Rete engine, Map<Template, QueryObjTypeNode> inputNodes) {
        super();
        this.engine = engine;
        this.objectTypeNodesMap = inputNodes;
        this.tval = new TemplateValidation(engine);
    }

    public void setValidateQuery(boolean valid) {
        this.validate = valid;
    }

    public boolean getValidateQuery() {
        return this.validate;
    }

    /**
     * Here is a description of the compilation algorithm. 1. iterate over the conditional elements
     * i. generate the alpha nodes a. literal constraints generate alpha node b. predicate
     * constaints that compare against a literal generate alpha node ii. calculate the bindings a.
     * each binding has a rowId b. NOT and EXIST CE do not increment the rowId 2. iterate over the
     * conditional elements i. generate the beta nodes ii. attach the Left Input adapater nodes iii.
     * attach the join nodes to the alpha nodes 3. create the QueryResultNode and attach it to the
     * last node.
     *
     * <p>This means the query compiler takes a 2 pass approach to compiling rules. At the start of
     * the method, it sets 3 attributes to null: prevCE, prevJoinNode, joinNode. Those attributes
     * are used by the compile join methods, so it's important to set it to null at the start. If we
     * don't the next rule won't compile correctly.
     */
    public boolean addQuery(Query query) {
        query.resolveTemplates(engine);
        this.currentQuery = (Defquery) query;
        QueryRootNode queryRoot = engine.getRootNode().createQueryRoot(engine);
        currentQuery.setQueryNetwork(queryRoot);
        if (query.getConditions() != null && query.getConditions().length > 0) {
            try {
                Condition[] conds = this.getRuleConditions(query);
                int[] rows = queryRows(conds);
                for (int idx = 0; idx < conds.length; idx++) {
                    Condition con = conds[idx];
                    con.getCompiler(this).compile(con, rows[idx], query);
                }
                compileJoins(query, conds);
                BaseNode last = query.getLastNode();
                QueryResultNode resultNode = new QueryResultNode(engine.nextNodeId());
                resultNode.setQuery(currentQuery);
                last.addSuccessorNode(resultNode, engine, null);
                currentQuery.setQueryResultNode(resultNode);
                engine.declareDefquery(query);
                this.currentQuery = null;
                return true;
            } catch (AssertException e) {
                CompileEvent ce = new CompileEvent(query, CompileEvent.Kind.INVALID_RULE);
                ce.setMessage(Messages.getString("RuleCompiler.assert.error"));
                this.notifyListener(ce);
                log.debug(e.toString(), e);
                this.currentQuery = null;
                return false;
            }
        }
        return false;
    }

    /* Eclipse will compile with ConditionsList as Arraylist<Condition and cast for addAll. JDK does not */
    public Condition[] getRuleConditions(Query query) {
        Condition[] conditions = query.getConditions();
        ArrayList<Object> conditionList = new ArrayList<>();
        boolean hasAnd = false;
        for (int idx = 0; idx < conditions.length; idx++) {
            if (conditions[idx] instanceof AndCondition) {
                AndCondition and = (AndCondition) conditions[idx];
                conditionList.addAll((Collection<?>) and.getNestedConditionalElement());
                hasAnd = true;
            } else {
                conditionList.add(conditions[idx]);
            }
        }
        if (hasAnd) {
            // we create a new array of conditions from the ArrayList
            Condition[] newlist = new Condition[conditionList.size()];
            conditions = conditionList.toArray(newlist);
        }
        return positiveFirst(conditions);
    }

    /**
     * A query's first condition must be a positive pattern, whose join starts the tuples: leading
     * negated patterns and tests (which can only use parameters, their own variables and globals)
     * move after the first positive pattern, which changes no answer; a query with none starts from
     * the initial fact. A leading (not ...) used to be compiled as a positive pattern.
     */
    private Condition[] positiveFirst(Condition[] conditions) {
        int first = -1;
        for (int idx = 0; idx < conditions.length; idx++) {
            Condition c = conditions[idx];
            boolean negatedOrTest =
                    c instanceof TestCondition
                            || (c.getClass() == ObjectCondition.class
                                    && ((ObjectCondition) c).getNegated());
            if (!negatedOrTest) {
                first = idx;
                break;
            }
        }
        if (first == 0) {
            return conditions;
        }
        List<Condition> ordered = new ArrayList<>();
        if (first < 0) {
            ObjectCondition init = new ObjectCondition();
            init.setTemplateName(engine.getInitFact().getName());
            init.setTemplate(engine.getInitFact());
            ordered.add(init);
            ordered.addAll(java.util.Arrays.asList(conditions));
        } else {
            ordered.add(conditions[first]);
            for (int idx = 0; idx < conditions.length; idx++) {
                if (idx != first) {
                    ordered.add(conditions[idx]);
                }
            }
        }
        return ordered.toArray(new Condition[0]);
    }

    /**
     * implementation uses the deftemplate for the HashMap key and the node for the value. If the
     * node already exists in the HashMap, or the key already exists, the compiler will not add it
     * to the network.
     */
    public void addObjectTypeNode(QueryObjTypeNode node) {
        if (!this.objectTypeNodesMap.containsKey(node.getDeftemplate())) {
            this.objectTypeNodesMap.put(node.getDeftemplate(), node);
        }
        // if it is the objectTypeNode for InitialFact, we go ahead and create
        // the Left Input Adapter node for it
        if (node.getDeftemplate() instanceof InitialFact) {
            try {
                IFLIANode lian = new IFLIANode(this.engine.nextNodeId());
                node.addSuccessorNode(lian, engine, engine.workingMem);
            } catch (AssertException e) {

            }
        }
    }

    /** Method will remove the ObjectTypeNode and call clear on it. */
    public void removeObjectTypeNode(QueryObjTypeNode node) {
        this.objectTypeNodesMap.remove(node.getDeftemplate());
        node.removeAllSuccessors();
    }

    /** if the ObjectTypeNode does not exist, the method will return null. */
    public QueryObjTypeNode getObjectTypeNode(Template template) {
        return this.objectTypeNodesMap.get(template);
    }

    /**
     * @param templateName
     * @return
     */
    public QueryObjTypeNode findObjectTypeNode(String templateName) {
        Iterator<Template> itr = this.objectTypeNodesMap.keySet().iterator();
        Template tmpl = null;
        while (itr.hasNext()) {
            tmpl = itr.next();
            if (tmpl.getName().equals(templateName)) {
                break;
            }
        }
        if (tmpl != null) {
            return this.objectTypeNodesMap.get(tmpl);
        } else {
            log.debug(Messages.getString("RuleCompiler.deftemplate.error")); // $NON-NLS-1$
            return null;
        }
    }

    public QueryObjTypeNode findQueryObjTypeNode(Template template) {
        return this.currentQuery.getQueryRootNode().findQueryObjTypeNode(template);
    }

    /**
     * Implementation will check to see if the
     *
     * @see org.morendo.rete.RuleCompiler#addListener(org.morendo.rete.CompilerListener)
     */
    public void addListener(CompilerListener listener) {
        if (!this.listener.contains(listener)) {
            this.listener.add(listener);
        }
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rete.RuleCompiler#removeListener(woolfel.engine.rete.CompilerListener)
     */
    public void removeListener(CompilerListener listener) {
        this.listener.remove(listener);
    }

    public Rete getEngine() {
        return engine;
    }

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
        // need to enhance this to handle multiple
        if (cnstr.hasIntraFactJoin()) {
            QueryIntraFactNode ifnode = new QueryIntraFactNode(engine.nextNodeId());
            BoundConstraint first = cnstr.getFirstIFJ();
            Binding rightbind = (query.getBinding((String) first.getValue()));
            Slot left = (Slot) templ.getSlot(cnstr.getName()).clone();
            Slot right = (Slot) templ.getSlot(rightbind.getLeftIndex()).clone();
            ifnode.setSlot(left);
            ifnode.setRightSlot(right);
            ifnode.incrementUseCount();
            if (first.getNegated()) {
                ifnode.setOperator(Operator.NOTEQUAL);
            } else {
                ifnode.setOperator(Operator.EQUAL);
            }
            current = ifnode;
        } else if (parameter) {
            // a declared parameter: the node filters on the value given to run-query.
            // Any other variable is a plain binding, resolved by the joins as in a rule.
            QueryParameterNode qpn = new QueryParameterNode(engine.nextNodeId());
            qpn.setParameterName(cnstr.getVariableName());
            // a copy: setting the parameter value must not change the template's default
            Slot slot = (Slot) templ.getSlot(cnstr.getName()).clone();
            qpn.setSlot(slot);
            ((Defquery) query).addQueryParameterNode(qpn);
            current = qpn;
        }
        return current;
    }

    /**
     * @param cnstr
     * @param templ
     * @param rule
     * @param position
     * @return
     */
    /**
     * True when the predicate refers to a variable that an earlier pattern bound and that is not a
     * query parameter; such a predicate compares two facts and belongs in the join.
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

    /**
     * The row each condition's fact takes in the query's tuples, as in a rule: a positive pattern
     * and an only add one; an exists or multiple adds none, except as the first condition of
     * several, whose join passes on the matching fact as row 0.
     */
    static int[] queryRows(Condition[] conds) {
        int[] rows = new int[conds.length];
        int counter = 0;
        for (int idx = 0; idx < conds.length; idx++) {
            rows[idx] = counter;
            if (conds[idx] instanceof ObjectCondition oc && !oc.getNegated()) {
                boolean quantifier =
                        oc instanceof ExistCondition || oc instanceof MultipleCondition;
                if (!quantifier || (idx == 0 && conds.length > 1)) {
                    counter++;
                }
            }
        }
        return rows;
    }

    public void compileJoins(Query query, Condition[] conds) throws AssertException {
        QueryBaseJoin prevJoinNode = null;
        QueryBaseJoin joinNode = null;
        Condition prevCE = null;
        // only if there's more than 1 condition do we attempt to
        // create the join nodes. A rule with just 1 condition has
        // no joins
        if (conds.length > 1) {
            int[] rows = queryRows(conds);
            // previous Condition
            prevCE = conds[0];
            // this.compileFirstJoin(engine, memory); moved to the
            // ConditionCompiler.compileFirstJoin method
            prevCE.getCompiler(this).compileFirstJoin(prevCE, query);

            // now compile the remaining conditions
            for (int idx = 1; idx < conds.length; idx++) {
                Condition cdt = conds[idx];

                // the condition's row in the tuple, not its index
                joinNode = cdt.getCompiler(this).compileJoin(cdt, rows[idx], query, prevCE);
                cdt.getCompiler(this).connectJoinNode(prevCE, cdt, prevJoinNode, joinNode);

                // now we set the previous node to current
                prevCE = cdt;
                prevJoinNode = joinNode;
                query.addJoinNode(joinNode);
            }
        } else if (conds.length == 1) {
            conds[0].getCompiler(this).compileSingleCE(query);
        }
    }

    /**
     * Method will attach a new JoinNode to an ancestor node. An ancestor could be LIANode,
     * AlphaNode or BetaNode.
     *
     * @param last
     * @param join
     * @throws AssertException
     */
    public void attachJoinNode(BaseNode last, BaseJoin join) throws AssertException {
        if (last instanceof BaseAlpha baseAlpha) {
            (baseAlpha).addSuccessorNode(join, engine, null);
        } else if (last instanceof BaseJoin baseJoin) {
            (baseJoin).addSuccessorNode(join, engine, null);
        }
    }

    public void attachJoinNode(BaseNode last, QueryBaseJoin join) throws AssertException {
        // query nodes descend from BaseNode, not from the rule network's BaseAlpha/BaseJoin
        if (last instanceof org.morendo.rete.query.QueryBaseAlpha queryAlpha) {
            queryAlpha.addSuccessorNode(join, engine, null);
        } else if (last instanceof QueryBaseJoin queryJoin) {
            queryJoin.addSuccessorNode(join, engine, null);
        } else if (last instanceof BaseAlpha baseAlpha) {
            baseAlpha.addSuccessorNode(join, engine, null);
        } else if (last instanceof BaseJoin baseJoin) {
            baseJoin.addSuccessorNode(join, engine, null);
        }
    }

    /**
     * method will find the first LeftInputAdapter node for the ObjectTypeNode. There should only be
     * one that is a direct successor.
     *
     * @param otn
     * @return
     */
    public QueryLIANode findQueryLIANode(QueryObjTypeNode otn) {
        QueryLIANode node = null;
        if (otn.getSuccessorNodes() != null && otn.getSuccessorNodes().length > 0) {
            Object[] nodes = otn.getSuccessorNodes();
            for (int idx = 0; idx < nodes.length; idx++) {
                if (nodes[idx] instanceof QueryLIANode) {
                    node = (QueryLIANode) nodes[idx];
                    break;
                }
            }
        }
        return node;
    }

    public void fireErrorEvent(Object reason) {}

    /**
     * basic method iterates over the listeners and passes the event, checking what kind of event it
     * is and calling the appropriate method.
     *
     * @param event
     */
    public void notifyListener(CompileEvent event) {
        Iterator<CompilerListener> itr = this.listener.iterator();
        // engine.writeMessage(event.getMessage());
        while (itr.hasNext()) {
            CompilerListener listen = itr.next();
            CompileEvent.Kind etype = event.getEventType();
            if (etype == CompileEvent.Kind.ADD_RULE) {
                listen.ruleAdded(event);
            } else if (etype == CompileEvent.Kind.REMOVE_RULE) {
                listen.ruleRemoved(event);
            } else {
                listen.compileError(event);
            }
        }
    }

    public Map<Template, QueryObjTypeNode> getObjectTypeNodeMap() {
        return objectTypeNodesMap;
    }
}
