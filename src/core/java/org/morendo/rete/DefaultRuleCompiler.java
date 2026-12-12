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
import org.morendo.rule.*;

import java.util.ArrayList;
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
public class DefaultRuleCompiler implements RuleCompiler {

    /** */
    private WorkingMemory memory = null;

    private Rete engine = null;
    private Map<Template, ObjectTypeNode> inputnodes = null;
    private Module currentMod = null;

    /** Thread-safe: the GUI adds and removes listeners on the EDT while rules compile. */
    private java.util.List<CompilerListener> listener =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    protected boolean validate = true;
    protected TemplateValidation tval = null;

    public static final String FUNCTION_NOT_FOUND =
            Messages.getString("CompilerProperties.function.not.found"); // $NON-NLS-1$
    public static final String INVALID_FUNCTION =
            Messages.getString("CompilerProperties.invalid.function"); // $NON-NLS-1$
    public static final String ASSERT_ON_PROPOGATE =
            Messages.getString("CompilerProperties.assert.on.add"); // $NON-NLS-1$

    protected Logger log = LogManager.getLogger(DefaultRuleCompiler.class);

    public DefaultRuleCompiler(Rete engine, Map<Template, ObjectTypeNode> inputNodes) {
        super();
        this.engine = engine;
        this.inputnodes = inputNodes;
        this.tval = new TemplateValidation(engine);
    }

    public void setValidateRule(boolean valid) {
        this.validate = valid;
    }

    public boolean getValidateRule() {
        return this.validate;
    }

    public void setWorkingMemory(WorkingMemory wm) {
        this.memory = wm;
    }

    /**
     * Here is a description of the compilation algorithm. 1. iterate over the conditional elements
     * i. generate the alpha nodes a. literal constraints generate alpha node b. predicate
     * constaints that compare against a literal generate alpha node ii. calculate the bindings a.
     * each binding has a rowId b. NOT and EXIST CE do not increment the rowId 2. iterate over the
     * conditional elements i. generate the beta nodes ii. attach the Left Input adapater nodes iii.
     * attach the join nodes to the alpha nodes 3. create the terminal node and attach to the last
     * join node.
     *
     * <p>This means the rule compiler takes a 2 pass approach to compiling rules. At the start of
     * the method, it sets 3 attributes to null: prevCE, prevJoinNode, joinNode. Those attributes
     * are used by the compile join methods, so it's important to set it to null at the start. If we
     * don't the next rule won't compile correctly.
     */
    public boolean addRule(Rule rule) {
        // the rule is added whole, and then an error met while matching the facts is thrown
        engine.beginChange();
        try {
            return compileRule(rule);
        } finally {
            engine.endChange();
        }
    }

    private boolean compileRule(Rule rule) {
        // a rule's definition is a change of its own: the activations it makes on existing facts
        // are the most recent, and among one change's activations definition order decides
        rule.setOrdinal(engine.nextRuleOrdinal());
        engine.tick();
        rule.resolveTemplates(engine);
        rule.getComplexity().calculateComplexity();
        if (!this.validate
                || (this.validate && this.tval.analyze(rule) == Analysis.VALIDATION_PASSED)) {
            // we have to set the attributes to null, before we start compiling a rule.

            // we've set the attributes to null, so we can compile now!!

            if (rule.getConditions() != null && rule.getConditions().length > 0) {
                // we check the name of the rule to see if it is for a specific
                // module. if it is, we have to add it to that module
                this.setModule(rule);
                this.removeEarlierDefinition(rule);
                try {
                    Condition[] conds = this.getRuleConditions(rule);
                    // first we create the constraints, before creating the Conditional
                    // elements which include joins
                    // we use a counter and only increment it to make sure the
                    // row index of the bindings are accurate. this makes it simpler
                    // for the rule compiler and compileJoins is cleaner and does
                    // less work.
                    int[] rows = rowsOf(conds);
                    for (int idx = 0; idx < conds.length; idx++) {
                        Condition con = conds[idx];
                        // compile object conditions
                        // implement in the ObjectConditionCompiler.compile or
                        // ExistConditionCompiler.compile
                        con.getCompiler(this)
                                .compile(con, rows[idx], rule, rule.getRememberMatch());
                    }
                    // now we compile the joins
                    compileJoins(rule, conds);

                    BaseNode last = rule.getLastNode();
                    TerminalNode tnode = createTerminalNode(rule);

                    attachTerminalNode(last, tnode);
                    // compile the actions
                    checkActionVariables(rule);
                    compileActions(rule, rule.getActions());
                    // the rule is complete: connect it to the network and replay the facts
                    attachPendingInputs();
                    // compile the modification actions
                    compileActions(rule, rule.getModificationActions());
                    // now we pass the bindings to the rule, so that actions can
                    // resolve the bindings

                    // now we add the rule to the module
                    currentMod.addRule(rule);
                    CompileEvent ce = new CompileEvent(rule, CompileEvent.Kind.ADD_RULE);
                    ce.setRule(rule);
                    ce.setMessage("Complexity: " + rule.getComplexity().getValue());
                    this.notifyListener(ce);
                    return true;
                } catch (AssertException e) {
                    log.debug(e.toString(), e);
                    // as below: the nodes already attached go with the rule
                    this.pendingInputs.clear();
                    currentMod.removeRule(rule, engine, engine.getWorkingMemory());
                    reject(rule, Messages.getString("RuleCompiler.assert.error") + ": " + e);
                    return false;
                } catch (RuntimeException e) {
                    // a rule that fails half-way must leave nothing behind: its pending inputs
                    // would be wired in by the next rule and bring it to life
                    this.pendingInputs.clear();
                    currentMod.removeRule(rule, engine, engine.getWorkingMemory());
                    reject(rule, e.getMessage() != null ? e.getMessage() : e.toString());
                    throw e;
                }
            } else if (rule.getConditions().length == 0) {
                this.setModule(rule);
                this.removeEarlierDefinition(rule);
                // the rule has no LHS, this means it only has actions
                BaseNode last = this.inputnodes.get(engine.initFact);
                TerminalNode tnode = createTerminalNode(rule);
                checkActionVariables(rule);
                compileActions(rule, rule.getActions());
                attachTerminalNode(last, tnode);
                // now we add the rule to the module
                currentMod.addRule(rule);
                CompileEvent ce = new CompileEvent(rule, CompileEvent.Kind.ADD_RULE);
                ce.setRule(rule);
                this.notifyListener(ce);
                return true;
            }
            return false;
        } else {
            // we need to print out a message saying the rule was not valid
            Summary error = this.tval.getErrors();
            engine.writeMessage(
                    "Rule " + rule.getName() + " was not added. ",
                    Constants.DEFAULT_OUTPUT); // $NON-NLS-1$ //$NON-NLS-2$
            engine.writeMessage(error.getMessage(), Constants.DEFAULT_OUTPUT);
            Summary warn = this.tval.getWarnings();
            engine.writeMessage(warn.getMessage(), Constants.DEFAULT_OUTPUT);
            reject(rule, error.getMessage().strip());
            return false;
        }
    }

    /**
     * The variables of the actions, checked when the rule is defined as in CLIPS: one that no
     * pattern and no bind gives a value, a loop variable given another value.
     */
    private static void checkActionVariables(Rule rule) {
        for (Object actions : new Object[] {rule.getActions(), rule.getModificationActions()}) {
            String problem =
                    org.morendo.rete.functions.control.VariableCheck.check(
                            actions, name -> rule.getBinding(name) != null);
            if (problem != null) {
                throw new IllegalArgumentException(
                        problem + " in the actions of " + rule.getName());
            }
        }
    }

    /** Tells the listeners that the rule was not added, and why. */
    private void reject(Rule rule, String reason) {
        CompileEvent event = new CompileEvent(rule, CompileEvent.Kind.INVALID_RULE);
        event.setRule(rule);
        event.setMessage("was not added: " + reason);
        this.notifyListener(event);
    }

    public Condition[] getRuleConditions(Rule rule) {
        Condition[] conditions = rule.getConditions();
        ArrayList<Object> conditionList = new ArrayList<>();
        boolean hasAnd = false;
        for (int idx = 0; idx < conditions.length; idx++) {
            if (conditions[idx] instanceof AndCondition) {
                AndCondition and = (AndCondition) conditions[idx];
                conditionList.addAll(and.getNestedConditionalElement());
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
        return conditions;
    }

    /**
     * A defrule with the name of a rule the module already has replaces it, as in CLIPS: the old
     * rule (every member, if it was written with an or group) is removed before the new one is
     * compiled. The members of a new or group come one after another, so only the first one
     * removes.
     */
    private void removeEarlierDefinition(Rule rule) {
        String written = rule.getName();
        if (rule instanceof Defrule member && member.getOrGroup() != null) {
            if (member.getOrIndex() != 1) {
                return;
            }
            written = member.getOrGroup();
        }
        for (Rule old : currentMod.findRules(written)) {
            currentMod.removeRule(old, engine, engine.getWorkingMemory());
        }
    }

    public void setModule(Rule rule) {
        // we check the name of the rule to see if it is for a specific
        // module. if it is, we have to add it to that module
        if (rule.getName().indexOf("::") > 0) { // $NON-NLS-1$
            String text = rule.getName();
            String[] sp = text.split("::"); // $NON-NLS-1$
            rule.setName(sp[1]);
            String modName = sp[0]; // module names are case-sensitive, as in CLIPS
            currentMod = engine.findModule(modName);
            if (currentMod == null) {
                engine.addModule(modName, false);
                currentMod = engine.findModule(modName);
            }
        } else {
            currentMod = engine.getCurrentFocus();
        }
        rule.setModule(currentMod);
    }

    /**
     * The method is responsible for creating the right terminal node based on the settings for the
     * rule.
     *
     * @param rl
     * @return
     */
    /** An effective date, an expiration date or both: either one alone restricts the rule. */
    private static boolean hasDates(Rule rl) {
        return rl.getExpirationDate() > 0 || rl.getEffectiveDate() > 0;
    }

    protected TerminalNode createTerminalNode(Rule rl) {
        TerminalNode tnode;
        if (rl.getModificationActions() != null && rl.getModificationActions().length > 0) {
            MLTerminalNode mlnode = new MLTerminalNode(engine.nextNodeId(), rl);
            mlnode.setNoAgenda(rl.getNoAgenda());
            tnode = mlnode;
        } else if (rl.getNoAgenda() && !hasDates(rl)) {
            tnode = new NoAgendaTNode(engine.nextNodeId(), rl);
        } else if (rl.getNoAgenda()) {
            tnode = new NoAgendaTNode2(engine.nextNodeId(), rl);
        } else if (hasDates(rl)) {
            tnode = new TerminalNode3(engine.nextNodeId(), rl);
        } else {
            tnode = new TerminalNode2(engine.nextNodeId(), rl);
        }
        rl.setTerminalNode(tnode);
        return tnode;
    }

    /**
     * implementation uses the deftemplate for the HashMap key and the node for the value. If the
     * node already exists in the HashMap, or the key already exists, the compiler will not add it
     * to the network.
     */
    public void addObjectTypeNode(ObjectTypeNode node) {
        if (!this.inputnodes.containsKey(node.getDeftemplate())) {
            this.inputnodes.put(node.getDeftemplate(), node);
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
    public void removeObjectTypeNode(ObjectTypeNode node) {
        this.inputnodes.remove(node.getDeftemplate());
        node.clear(this.memory);
        node.clearSuccessors();
    }

    /** if the ObjectTypeNode does not exist, the method will return null. */
    public ObjectTypeNode getObjectTypeNode(Template template) {
        return this.inputnodes.get(template);
    }

    /**
     * @param templateName
     * @return
     */
    public ObjectTypeNode findObjectTypeNode(String templateName) {
        // the template the rule's pattern resolved to: MODULE::name, then the module in focus,
        // MAIN and every other module (it used to answer the last template when none matched)
        Template tmpl = engine.findTemplate(templateName);
        ObjectTypeNode otn = tmpl == null ? null : this.inputnodes.get(tmpl);
        if (otn == null) {
            log.debug(Messages.getString("RuleCompiler.deftemplate.error")); // $NON-NLS-1$
        }
        return otn;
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

    public WorkingMemory getMemory() {
        return memory;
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
    public BaseAlpha2 compileConstraint(LiteralConstraint cnstr, Template templ, Rule rule) {
        BaseAlpha2 current = null;
        if (templ.getSlot(cnstr.getName()) != null) {
            Slot sl = slotOf(cnstr, templ);
            Object sval = ConversionUtils.convert(sl.getValueType(), cnstr.getValue());
            sl.value = sval;
            if (rule.getRememberMatch()) {
                current = new AlphaNode(engine.nextNodeId());
            } else {
                current = new NoMemANode(engine.nextNodeId());
            }
            current.setSlot(sl);
            if (cnstr.getNegated()) {
                current.setOperator(Operator.NOTEQUAL);
            } else {
                current.setOperator(Operator.EQUAL);
            }
            current.incrementUseCount();
            // we increment the node use count when when create a new
            // AlphaNode for the LiteralConstraint
            templ.getSlot(cnstr.getName()).incrementNodeCount();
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
    public BaseAlpha2 compileConstraint(AndLiteralConstraint cnstr, Template templ, Rule rule) {
        BaseAlpha2 current = null;
        if (templ.getSlot(cnstr.getName()) != null) {
            Slot2 sl = new Slot2(cnstr.getName());
            sl.setId(Constraint.columnOf(cnstr, templ));
            Object sval = cnstr.getValue();
            sl.setValue(sval);
            if (rule.getRememberMatch()) {
                current = new AlphaNodeAnd(engine.nextNodeId());
            } else {
                current = new NoMemAnd(engine.nextNodeId());
            }
            current.setSlot(sl);
            current.incrementUseCount();
            // we increment the node use count when when create a new
            // AlphaNode for the LiteralConstraint
            templ.getSlot(cnstr.getName()).incrementNodeCount();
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
    public BaseAlpha2 compileConstraint(OrLiteralConstraint cnstr, Template templ, Rule rule) {
        BaseAlpha2 current = null;
        if (templ.getSlot(cnstr.getName()) != null) {
            Slot2 sl = new Slot2(cnstr.getName());
            sl.setId(Constraint.columnOf(cnstr, templ));
            Object sval = cnstr.getValue();
            sl.setValue(sval);
            if (rule.getRememberMatch()) {
                current = new AlphaNodeOr(engine.nextNodeId());
            } else {
                current = new NoMemOr(engine.nextNodeId());
            }
            current.setSlot(sl);
            current.incrementUseCount();
            // we increment the node use count when when create a new
            // AlphaNode for the LiteralConstraint
            templ.getSlot(cnstr.getName()).incrementNodeCount();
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
    public BaseAlpha2 compileConstraint(
            BoundConstraint cnstr, Template templ, Rule rule, int position) {
        return compileConstraint(cnstr, templ, rule, position, java.util.Map.of());
    }

    /**
     * As {@link #compileConstraint(BoundConstraint, Template, Rule, int)}; local maps the variables
     * the pattern itself declares to their columns, which a variable of a negated pattern (never
     * bound on the rule) is found in. Answers the first node of {@link #compileBoundConstraint}.
     */
    public BaseAlpha2 compileConstraint(
            BoundConstraint cnstr,
            Template templ,
            Rule rule,
            int position,
            java.util.Map<String, Integer> local) {
        List<BaseAlpha2> nodes = compileBoundConstraint(cnstr, templ, rule, position, local);
        return nodes.isEmpty() ? null : nodes.get(0);
    }

    /**
     * Adds the binding a bound constraint declares to the rule, and answers the alpha nodes of its
     * intra-fact chain, one per variable of the same pattern it is compared with ({@code (c
     * ?c&~?a&~?b)}), to be linked in order; it used to compile the first only.
     */
    public List<BaseAlpha2> compileBoundConstraint(
            BoundConstraint cnstr,
            Template templ,
            Rule rule,
            int position,
            java.util.Map<String, Integer> local) {
        if (rule.getBinding(cnstr.getVariableName()) == null) {
            // if the HashMap doesn't already contain the binding, we create
            // a new one
            if (cnstr.getIsObjectBinding()) {
                Binding bind = new Binding();
                bind.setVarName(cnstr.getVariableName());
                bind.setLeftRow(position);
                bind.setLeftIndex(-1);
                bind.setIsObjectVar(true);
                rule.addBinding(cnstr.getVariableName(), bind);
            } else {
                Binding bind = new Binding();
                bind.setVarName(cnstr.getVariableName());
                bind.setLeftRow(position);
                bind.setLeftIndex(Constraint.columnOf(cnstr, templ));
                bind.setRowDeclared(position);
                cnstr.setFirstDeclaration(true);
                // we only add the binding to the rule if it is bindable
                // by that we mean the action of the rule can access the
                // variable
                if (cnstr.getBindableConstraint()) {
                    rule.addBinding(cnstr.getVariableName(), bind);
                }
            }
        }
        List<BaseAlpha2> nodes = new ArrayList<>();
        if (cnstr.hasIntraFactJoin()) {
            for (BoundConstraint other : cnstr.getIntraFactJoins()) {
                Binding rightbind = rule.getBinding((String) other.getValue());
                Integer column =
                        rightbind != null
                                ? Integer.valueOf(rightbind.getLeftIndex())
                                : local.get((String) other.getValue());
                if (column == null) {
                    throw new IllegalArgumentException(
                            "variable ?" + other.getValue() + " is used before it is bound");
                }
                IntraFactNode ifnode = new IntraFactNode(engine.nextNodeId());
                ifnode.setSlot(slotOf(cnstr, templ));
                ifnode.setRightSlot(slotAt(templ, column));
                ifnode.incrementUseCount();
                ifnode.setOperator(other.getNegated() ? Operator.NOTEQUAL : Operator.EQUAL);
                nodes.add(ifnode);
            }
        }
        return nodes;
    }

    /**
     * @param cnstr
     * @param templ
     * @param rule
     * @param position
     * @return
     */
    public BaseAlpha compileConstraint(
            PredicateConstraint cnstr, Template templ, Rule rule, int position) {
        return compileConstraint(cnstr, templ, rule, position, true);
    }

    /**
     * As {@link #compileConstraint(PredicateConstraint, Template, Rule, int)}; bindable is false
     * for a pattern whose variables are not the rule's (negated, exists, multiple), whose
     * predicate's variable then stays inside it.
     */
    public BaseAlpha compileConstraint(
            PredicateConstraint cnstr, Template templ, Rule rule, int position, boolean bindable) {
        BaseAlpha current = null;
        // for now we expect the user to write the predicate in this
        // way (> ?bind value), where the binding is first. this
        // needs to be updated so that we look at the order of the
        // parameters and set the node appropriately

        // we only create an AlphaNode if the predicate isn't
        // joining 2 bindings.
        if (!cnstr.isPredicateJoin()) {
            if (ConversionUtils.isPredicateOperatorCode(cnstr.getFunctionName())
                    && cnstr.isSimpleOperator()) {
                BaseAlpha2 node;
                Operator oprCode = ConversionUtils.getOperatorCode(cnstr.getFunctionName());
                if (cnstr.reverseOperator()) {
                    oprCode = ConversionUtils.getOppositeOperatorCode(oprCode);
                }
                Slot sl = slotOf(cnstr, templ);
                Object sval = ConversionUtils.convert(sl.getValueType(), cnstr.getValue());
                sl.value = sval;
                // create the alphaNode
                if (rule.getRememberMatch()) {
                    if (oprCode == Operator.EQUAL) {
                        node = new AlphaNode(engine.nextNodeId());
                    } else {
                        node = new NumericAlphaNode(engine.nextNodeId());
                    }
                } else {
                    node = new NoMemANode(engine.nextNodeId());
                }
                current = node;
                node.setSlot(sl);
                node.setOperator(oprCode);
                node.incrementUseCount();
                // we increment the node use count when when create a new
                // AlphaNode for the LiteralConstraint
                templ.getSlot(cnstr.getName()).incrementNodeCount();
            } else {
                // the function isn't a built in predicate function that
                // returns boolean true/false. We look up the function
                Function f = engine.findFunction(cnstr.getFunctionName());
                if (f == null) {
                    throw new IllegalArgumentException(
                            FUNCTION_NOT_FOUND + " " + cnstr.getFunctionName());
                }
                // any function may test the slot: deffunctions, evenp, member$, ... The value
                // is true unless it is FALSE, as in CLIPS
                Parameter[] parameters = new Parameter[cnstr.getParameters().size()];
                parameters = cnstr.getParameters().toArray(parameters);
                // configure the parameters
                compileParameters(parameters, cnstr, engine, templ, rule);

                AlphaNodePredConstr node =
                        new AlphaNodePredConstr(engine.nextNodeId(), f, parameters);
                node.slot = slotOf(cnstr, templ);
                node.incrementUseCount();
                current = node;
            }
        }
        Binding bind = new Binding();
        bind.setVarName(cnstr.getVariableName());
        bind.setLeftRow(position);
        bind.setLeftIndex(Constraint.columnOf(cnstr, templ));
        bind.setRowDeclared(position);
        // we only add the binding to the map if it doesn't already exist
        if (bindable && rule.getBinding(cnstr.getVariableName()) == null) {
            rule.addBinding(cnstr.getVariableName(), bind);
        }
        return current;
    }

    /**
     * A node's copy of the slot a constraint tests: the template's slot, or a field of a multislot
     * pattern, at a column after the template's slots.
     */
    public static Slot slotOf(Constraint c, Template templ) {
        if (c.getColumn() >= 0) {
            return field(c.getName(), c.getColumn());
        }
        return (Slot) templ.getSlot(c.getName()).clone();
    }

    /** A node's copy of the slot at a column, a field of a multislot pattern past the slots. */
    public static Slot slotAt(Template templ, int column) {
        if (column < templ.getNumberOfSlots()) {
            return (Slot) templ.getSlot(column).clone();
        }
        return field("field", column);
    }

    private static Slot field(String name, int column) {
        Slot sl = new Slot(name);
        sl.setId(column);
        sl.setValueType(ValueType.OBJECT);
        return sl;
    }

    public void compileParameters(
            Parameter[] parameters,
            PredicateConstraint constraint,
            Rete engine,
            Template template,
            Rule rule) {
        for (int px = 0; px < parameters.length; px++) {
            if (parameters[px] instanceof FunctionParam2 fp) {
                fp.configure(engine, rule);
            }
        }
        constraint.bindOwnVariable(parameters, Constraint.columnOf(constraint, template));
        constraint.bindLocalVariables(parameters);
    }

    public void compileJoins(Rule rule, Condition[] conds) throws AssertException {
        BaseJoin prevJoinNode = null;
        BaseJoin joinNode = null;
        Condition prevCE = null;
        // only if there's more than 1 condition do we attempt to
        // create the join nodes. A rule with just 1 condition has
        // no joins
        boolean testFirst = conds.length > 0 && conds[0] instanceof TestCondition;
        // a temporal element first is joined with the initial fact, so its window applies
        // (it had no join, and every fact matched however old)
        boolean temporalFirst = conds.length > 0 && conds[0] instanceof TemporalCondition;
        // a cubequery is a join as well (it had no left input, and the rule never fired)
        boolean cubeFirst = conds.length > 0 && conds[0] instanceof CubeQueryCondition;
        if (conds.length > 1 || testFirst || temporalFirst || cubeFirst) {
            int[] rows = rowsOf(conds);
            int start = 1;
            if (isNegatedPattern(conds[0]) || testFirst || temporalFirst || cubeFirst) {
                // a (test ...) first is evaluated against the initial fact as well
                // (not ...) first: the rule starts from the initial fact, row 0 of its tuples,
                // and the negated pattern is its first join
                prevCE = initialFactCondition();
                start = 0;
            } else {
                // previous Condition
                prevCE = conds[0];
                // this.compileFirstJoin(engine, memory); moved to the
                // ConditionCompiler.compileFirstJoin method
                prevCE.getCompiler(this).compileFirstJoin(prevCE, rule);
            }

            // now compile the remaining conditions
            for (int idx = start; idx < conds.length; idx++) {
                Condition cdt = conds[idx];

                if (idx == 0 && isNegatedPattern(cdt)) {
                    // nothing precedes the negated pattern, so it joins on nothing
                    joinNode = new NotJoin(engine.nextNodeId());
                    joinNode.setBindings(new Binding[0]);
                } else {
                    // the condition's row in the tuple, not its index among the conditions
                    joinNode = cdt.getCompiler(this).compileJoin(cdt, rows[idx], rule, prevCE);
                }
                cdt.getCompiler(this).connectJoinNode(prevCE, cdt, prevJoinNode, joinNode);

                // now we set the previous node to current
                prevCE = cdt;
                prevJoinNode = joinNode;
                rule.addJoinNode(joinNode);
            }
        } else if (conds.length == 1) {
            conds[0].getCompiler(this).compileSingleCE(rule);
        }
    }

    /** A plain negated pattern, (not (template ...)). */
    /**
     * The row each condition's fact takes in the rule's tuples (for a not, test or exists that adds
     * no fact, the row the fact being tested is put at, which is the width of the tuple). A
     * positive pattern adds a row. An exists or multiple adds none, except as the first condition
     * of several, where its join passes on the matching fact as the tuple's first row.
     */
    static int[] rowsOf(Condition[] conds) {
        int[] rows = new int[conds.length];
        int counter = startsWithInitialFact(conds) ? 1 : 0;
        for (int idx = 0; idx < conds.length; idx++) {
            rows[idx] = counter;
            Condition con = conds[idx];
            if (con instanceof ObjectCondition oc && !oc.getNegated()) {
                boolean quantifier =
                        con instanceof ExistCondition || con instanceof MultipleCondition;
                if (!quantifier || (idx == 0 && conds.length > 1)) {
                    counter++;
                }
            }
        }
        return rows;
    }

    static boolean isNegatedPattern(Condition condition) {
        return condition.getClass() == ObjectCondition.class
                && ((ObjectCondition) condition).getNegated();
    }

    /**
     * True when the rule's tuples begin with the initial fact: the rule opens with a negated
     * pattern followed by more conditions, with a forall, a (not (and ...)) group, a test, a
     * temporal element or a cubequery.
     */
    static boolean startsWithInitialFact(Condition[] conds) {
        return conds.length > 0
                && (conds[0] instanceof ForallCondition
                        || conds[0] instanceof NotAndCondition
                        || conds[0] instanceof TestCondition
                        || conds[0] instanceof TemporalCondition
                        || conds[0] instanceof CubeQueryCondition
                        || (conds.length > 1 && isNegatedPattern(conds[0])));
    }

    /** A condition standing for the initial fact, whose last node is its left input adapter. */
    private ObjectCondition initialFactCondition() {
        ObjectCondition init = new ObjectCondition();
        init.setTemplateName(engine.getInitFact().getName());
        init.setTemplate(engine.getInitFact());
        init.addNode(findLIANode(this.inputnodes.get(engine.getInitFact())));
        return init;
    }

    /**
     * The method is responsible for compiling the string form of the actions to the equivalent
     * functions.
     *
     * @param rule
     * @param acts
     * @param util
     */
    protected void compileActions(Rule rule, Action[] acts) {
        for (int idx = 0; idx < acts.length; idx++) {
            Action atn = acts[idx];
            atn.configure(engine, rule);
        }
    }

    protected void attachTerminalNode(BaseNode last, TerminalNode terminal) {
        if (last != null && terminal != null) {
            try {
                if (last instanceof BaseJoin baseJoin) {
                    (baseJoin).addSuccessorNode(terminal, engine, memory);
                } else if (last instanceof BaseAlpha baseAlpha) {
                    (baseAlpha).addSuccessorNode(terminal, engine, memory);
                }
            } catch (AssertException e) {

            }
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
        if (last instanceof BaseAlpha baseAlphaValue) {
            // attaching an alpha-side input replays the facts that node holds, so it is
            // postponed until every join and the terminal node of the rule are in place;
            // the facts then flow through the complete rule as if asserted afresh
            this.pendingInputs.add(new Object[] {baseAlphaValue, join});
        } else if (last instanceof BaseJoin baseJoinValue) {
            (baseJoinValue).addSuccessorNode(join, engine, memory);
        }
    }

    /** Alpha-side inputs recorded by {@link #attachJoinNode} for the rule being compiled. */
    private final java.util.List<Object[]> pendingInputs = new java.util.ArrayList<>();

    /** Connects the postponed inputs, in the order the conditions were compiled. */
    protected void attachPendingInputs() throws AssertException {
        try {
            for (Object[] pair : this.pendingInputs) {
                ((BaseAlpha) pair[0]).addSuccessorNode((BaseJoin) pair[1], engine, memory);
            }
        } finally {
            this.pendingInputs.clear();
        }
    }

    /**
     * method will find the first LeftInputAdapter node for the ObjectTypeNode. There should only be
     * one that is a direct successor.
     *
     * @param otn
     * @return
     */
    public LIANode findLIANode(ObjectTypeNode otn) {
        LIANode node = null;
        if (otn.getSuccessorNodes() != null && otn.getSuccessorNodes().length > 0) {
            Object[] nodes = otn.getSuccessorNodes();
            for (int idx = 0; idx < nodes.length; idx++) {
                if (nodes[idx] instanceof LIANode) {
                    node = (LIANode) nodes[idx];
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

    public Map<Template, ObjectTypeNode> getInputnodes() {
        return inputnodes;
    }
}
