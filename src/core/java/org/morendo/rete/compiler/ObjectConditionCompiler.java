package org.morendo.rete.compiler;

import org.morendo.rete.BaseAlpha;
import org.morendo.rete.BaseAlpha2;
import org.morendo.rete.BaseJoin;
import org.morendo.rete.BaseNode;
import org.morendo.rete.BaseSlot;
import org.morendo.rete.Binding;
import org.morendo.rete.CompileEvent;
import org.morendo.rete.DefaultQueryCompiler;
import org.morendo.rete.DefaultRuleCompiler;
import org.morendo.rete.GraphQueryCompiler;
import org.morendo.rete.HashedEqBNode;
import org.morendo.rete.HashedEqNJoin;
import org.morendo.rete.HashedNotEqBNode;
import org.morendo.rete.HashedNotEqNJoin;
import org.morendo.rete.IntraFactNode;
import org.morendo.rete.LIANode;
import org.morendo.rete.MultiSlot;
import org.morendo.rete.MultifieldNode;
import org.morendo.rete.NotJoin;
import org.morendo.rete.NotJoinFrst;
import org.morendo.rete.ObjectTypeNode;
import org.morendo.rete.Operator;
import org.morendo.rete.PredicateBNode;
import org.morendo.rete.QueryCompiler;
import org.morendo.rete.RuleCompiler;
import org.morendo.rete.Template;
import org.morendo.rete.ZJBetaNode;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.query.QueryBaseAlpha;
import org.morendo.rete.query.QueryBaseAlphaCondition;
import org.morendo.rete.query.QueryBaseJoin;
import org.morendo.rete.query.QueryFuncJoin;
import org.morendo.rete.query.QueryHashedEqJoin;
import org.morendo.rete.query.QueryHashedEqNot;
import org.morendo.rete.query.QueryHashedNeqJoin;
import org.morendo.rete.query.QueryHashedNeqNot;
import org.morendo.rete.query.QueryLIANode;
import org.morendo.rete.query.QueryNotJoin;
import org.morendo.rete.query.QueryNotJoinFrst;
import org.morendo.rete.query.QueryObjTypeNode;
import org.morendo.rete.query.QueryZeroJoin;
import org.morendo.rule.AndLiteralConstraint;
import org.morendo.rule.BoundConstraint;
import org.morendo.rule.Condition;
import org.morendo.rule.Constraint;
import org.morendo.rule.Defquery;
import org.morendo.rule.GraphQuery;
import org.morendo.rule.LiteralConstraint;
import org.morendo.rule.MultifieldConstraint;
import org.morendo.rule.ObjectCondition;
import org.morendo.rule.OrLiteralConstraint;
import org.morendo.rule.PredicateConstraint;
import org.morendo.rule.Query;
import org.morendo.rule.Rule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author HouZhanbin Oct 12, 2007 9:42:15 AM
 */
public class ObjectConditionCompiler extends AbstractConditionCompiler {

    public ObjectConditionCompiler(RuleCompiler ruleCompiler) {
        this.ruleCompiler = (DefaultRuleCompiler) ruleCompiler;
    }

    public ObjectConditionCompiler(QueryCompiler queryCompiler) {
        this.queryCompiler = (DefaultQueryCompiler) queryCompiler;
    }

    public ObjectConditionCompiler(GraphQueryCompiler queryCompiler) {
        this.graphCompiler = queryCompiler;
    }

    /** Compile a single ObjectCondition and create the alphaNodes and/or Bindings */
    public void compile(Condition condition, int position, Rule util, boolean alphaMemory) {
        ObjectCondition cond = (ObjectCondition) condition;
        ObjectTypeNode otn = ruleCompiler.findObjectTypeNode(cond.getTemplateName());
        if (otn != null) {
            expandMultifields(cond, cond.getTemplate());
            expandCrossPatternBindings(cond, util, position);
            BaseAlpha first = null;
            BaseAlpha previous = null;
            BaseAlpha current = null;
            Template templ = cond.getTemplate();

            addImpliedEqualities(cond, templ, util);
            Constraint[] constrs = cond.getConstraints();
            // the variables this pattern declares, with their slots: a later use of one in this
            // pattern tests the fact itself (an alpha node), not a join
            Map<String, Integer> local = localVariables(constrs, templ, util);
            for (Constraint c : constrs) {
                if (c instanceof PredicateConstraint pc) {
                    pc.setLocalVariables(local);
                    requireBound(pc, local, util);
                }
            }
            for (int idx = 0; idx < constrs.length; idx++) {
                Constraint cnstr = constrs[idx];
                // a repeat of a variable another slot of this pattern declared that also carries
                // a predicate or a chain, (b ?x&:(> ?x 1)) or (b ?x&~?y), must still equal that
                // slot: the equality node comes first, then the constraint's own
                BaseAlpha equality = repeatEquality(cnstr, local, templ);
                if (equality != null) {
                    if (first == null) {
                        first = equality;
                    } else {
                        try {
                            previous.addSuccessorNode(
                                    equality, ruleCompiler.getEngine(), ruleCompiler.getMemory());
                        } catch (AssertException e) {
                            // send an event
                        }
                    }
                    previous = equality;
                    current = equality;
                }
                if (cnstr instanceof MultifieldConstraint mc) {
                    if (mc.getBase() >= 0) {
                        current = multifieldNode(mc, templ);
                    }
                } else if (cnstr instanceof BoundConstraint bc
                        && isRepeatedLocal(bc, local, templ)) {
                    current = repeatedVariableNode(bc, local, templ);
                } else if (cnstr instanceof LiteralConstraint literalConstraint) {
                    current = ruleCompiler.compileConstraint(literalConstraint, templ, util);
                } else if (cnstr instanceof AndLiteralConstraint andLiteralConstraint) {
                    current = ruleCompiler.compileConstraint(andLiteralConstraint, templ, util);
                } else if (cnstr instanceof OrLiteralConstraint orLiteralConstraint) {
                    current = ruleCompiler.compileConstraint(orLiteralConstraint, templ, util);
                } else if (cnstr instanceof BoundConstraint bc) {
                    List<BaseAlpha2> chain =
                            ruleCompiler.compileBoundConstraint(bc, templ, util, position, local);
                    // every node but the last is linked here; the last one below
                    for (int cx = 0; cx < chain.size(); cx++) {
                        current = chain.get(cx);
                        if (cx == chain.size() - 1) {
                            break;
                        }
                        if (first == null) {
                            first = current;
                        } else {
                            try {
                                previous.addSuccessorNode(
                                        current,
                                        ruleCompiler.getEngine(),
                                        ruleCompiler.getMemory());
                            } catch (AssertException e) {
                                // send an event
                            }
                        }
                        previous = current;
                    }
                } else if (cnstr instanceof PredicateConstraint pcon) {
                    current =
                            ruleCompiler.compileConstraint(
                                    pcon, templ, util, position, cond.bindsVariables());
                    if (pcon.isPredicateJoin()) {
                        cond.setHasPredicateJoin(true);
                    }
                }
                // we add the node to the previous
                if (first == null) {
                    if (current != null) {
                        first = current;
                        previous = current;
                    }
                } else if (current != null && current != previous) {
                    try {
                        previous.addSuccessorNode(
                                current, ruleCompiler.getEngine(), ruleCompiler.getMemory());
                        // now set the previous to current
                        previous = current;
                    } catch (AssertException e) {
                        // send an event
                    }
                }
            }
            if (first != null) {
                attachAlphaNode(otn, first, cond);
            }
        }
    }

    /**
     * A predicate may read only variables an earlier pattern or a slot of its own pattern binds;
     * one bound nowhere was read as nil, so the predicate matched every fact.
     */
    private static void requireBound(
            PredicateConstraint pc, Map<String, Integer> local, Rule rule) {
        for (String name : pc.otherVariables()) {
            if (!local.containsKey(name) && rule.getBinding(name) == null) {
                throw new IllegalArgumentException(
                        "variable ?" + name + " is used before it is bound");
            }
        }
    }

    /**
     * The variables first declared in this pattern (by a slot variable or a predicate's own
     * variable), mapped to the slot that declares them; a variable an earlier pattern bound is not
     * local.
     */
    private static Map<String, Integer> localVariables(
            Constraint[] constrs, Template templ, Rule rule) {
        return localVariables(constrs, templ, rule::getBinding);
    }

    private static Map<String, Integer> localVariables(
            Constraint[] constrs,
            Template templ,
            java.util.function.Function<String, Binding> bindings) {
        Map<String, Integer> local = new HashMap<>();
        for (Constraint c : constrs) {
            String var = null;
            if (c instanceof BoundConstraint bc && !bc.getIsObjectBinding()) {
                var = bc.getVariableName();
            } else if (c instanceof PredicateConstraint pc) {
                var = pc.getVariableName();
            }
            if (var != null
                    && !local.containsKey(var)
                    && bindings.apply(var) == null
                    && templ.getSlot(c.getName()) != null) {
                local.put(var, Constraint.columnOf(c, templ));
            }
        }
        return local;
    }

    /**
     * A predicate on a variable an earlier pattern bound, {@code (b (y ?x&:(> ?x 3)))}, also
     * requires the slot to equal that variable: the equality becomes a bound constraint, which the
     * join tests.
     */
    private static void addImpliedEqualities(ObjectCondition cond, Template templ, Rule rule) {
        for (Constraint c : cond.getConstraints()) {
            if (c instanceof PredicateConstraint pc
                    && pc.getVariableName() != null
                    && templ.getSlot(pc.getName()) != null) {
                Binding earlier = rule.getBinding(pc.getVariableName());
                if (earlier != null
                        && earlier.getLeftIndex() >= 0
                        && !hasBoundConstraint(cond, pc, pc.getVariableName())) {
                    BoundConstraint eq = new BoundConstraint();
                    eq.setName(pc.getName());
                    eq.setColumn(pc.getColumn());
                    eq.setValue(pc.getVariableName());
                    cond.addConstraint(eq);
                }
            }
        }
    }

    private static boolean hasBoundConstraint(ObjectCondition cond, Constraint on, String var) {
        for (Constraint c : cond.getConstraints()) {
            if (c instanceof BoundConstraint bc
                    && on.getName().equals(bc.getName())
                    && on.getColumn() == bc.getColumn()
                    && var.equals(bc.getValue())) {
                return true;
            }
        }
        return false;
    }

    /** A slot variable that another slot of the same pattern declared: (pair (a ?x) (b ?x)). */
    private static boolean isRepeatedLocal(
            BoundConstraint bc, Map<String, Integer> local, Template templ) {
        if (bc.getIsObjectBinding()
                || bc.hasIntraFactJoin()
                || templ.getSlot(bc.getName()) == null) {
            return false;
        }
        Integer declaring = local.get(bc.getVariableName());
        return declaring != null && declaring != Constraint.columnOf(bc, templ);
    }

    /**
     * The equality node for a variable repeated in this pattern with a predicate or an intra-fact
     * chain on it ({@link #isRepeatedLocal} covers the plain repeat), else null.
     */
    private BaseAlpha repeatEquality(Constraint c, Map<String, Integer> local, Template templ) {
        String var;
        if (c instanceof BoundConstraint bc
                && !bc.getIsObjectBinding()
                && !bc.getNegated()
                && bc.hasIntraFactJoin()) {
            var = bc.getVariableName();
        } else if (c instanceof PredicateConstraint pc && pc.getVariableName() != null) {
            var = pc.getVariableName();
        } else {
            return null;
        }
        if (templ.getSlot(c.getName()) == null) {
            return null;
        }
        Integer declaring = local.get(var);
        if (declaring == null || declaring == Constraint.columnOf(c, templ)) {
            return null;
        }
        IntraFactNode ifnode = new IntraFactNode(ruleCompiler.getEngine().nextNodeId());
        ifnode.setSlot(DefaultRuleCompiler.slotOf(c, templ));
        ifnode.setRightSlot(DefaultRuleCompiler.slotAt(templ, declaring));
        ifnode.incrementUseCount();
        ifnode.setOperator(Operator.EQUAL);
        return ifnode;
    }

    /** The alpha node comparing the slot with the slot that declared its variable. */
    private BaseAlpha repeatedVariableNode(
            BoundConstraint bc, Map<String, Integer> local, Template templ) {
        IntraFactNode ifnode = new IntraFactNode(ruleCompiler.getEngine().nextNodeId());
        ifnode.setSlot(DefaultRuleCompiler.slotOf(bc, templ));
        ifnode.setRightSlot(DefaultRuleCompiler.slotAt(templ, local.get(bc.getVariableName())));
        ifnode.incrementUseCount();
        ifnode.setOperator(bc.getNegated() ? Operator.NOTEQUAL : Operator.EQUAL);
        return ifnode;
    }

    /** The node splitting the multislot into the segmentations the sequence allows. */
    private BaseAlpha multifieldNode(MultifieldConstraint mc, Template templ) {
        List<MultifieldConstraint.Element> elements = mc.getElements();
        boolean[] multi = new boolean[elements.size()];
        for (int idx = 0; idx < multi.length; idx++) {
            multi[idx] = elements.get(idx).multi();
        }
        MultifieldNode node =
                new MultifieldNode(
                        ruleCompiler.getEngine().nextNodeId(),
                        mc.getName(),
                        templ.getColumnIndex(mc.getName()),
                        mc.getBase(),
                        multi);
        node.incrementUseCount();
        return node;
    }

    /**
     * Prepares a pattern's multislot constraints. A sequence of fields, {@code (items $?a b $?c)},
     * and the constraints on a multislot written as one field, {@code (items a)} or {@code (items
     * ?x)}, which match a list of exactly one field as in CLIPS, get the columns after the
     * template's slots (one per element, from the sequence's base), and the elements' constraints
     * join the pattern's right after their sequence, to test those columns like slots. A wildcard
     * on a single-field slot, {@code (k ?)}, tests nothing. Done once per pattern.
     */
    static void expandMultifields(ObjectCondition cond, Template templ) {
        if (cond.isMultifieldExpanded()) {
            return;
        }
        Constraint[] written = cond.getConstraints();
        Map<String, List<Constraint>> singles = new LinkedHashMap<>();
        for (Constraint c : written) {
            if (isSingleField(c) && templ.getSlot(c.getName()) instanceof MultiSlot) {
                singles.computeIfAbsent(c.getName(), k -> new ArrayList<>()).add(c);
            }
        }
        List<Constraint> all = new ArrayList<>();
        Set<Constraint> compiledOnly = Collections.newSetFromMap(new IdentityHashMap<>());
        List<MultifieldConstraint> sequences = new ArrayList<>();
        for (Constraint c : written) {
            if (c instanceof MultifieldConstraint mc) {
                BaseSlot slot = templ.getSlot(mc.getName());
                if (slot instanceof MultiSlot) {
                    sequences.add(mc);
                    all.add(mc);
                    for (MultifieldConstraint.Element e : mc.getElements()) {
                        for (Constraint ec : e.constraints()) {
                            if (!cond.bindsVariables() && ec instanceof BoundConstraint bc) {
                                bc.setBindableConstraint(false);
                            }
                            all.add(ec);
                            compiledOnly.add(ec);
                        }
                    }
                } else if (slot != null) {
                    if (mc.getElements().size() != 1
                            || !mc.getElements().get(0).constraints().isEmpty()) {
                        throw new IllegalArgumentException(
                                "slot "
                                        + mc.getName()
                                        + " of "
                                        + templ.getName()
                                        + " holds one value: a sequence of fields needs a"
                                        + " multislot");
                    }
                    // ? or $? on a single-field slot: any value, nothing to test
                    all.add(mc);
                } else {
                    all.add(mc);
                }
            } else if (singles.containsKey(c.getName()) && isSingleField(c)) {
                List<Constraint> field = singles.remove(c.getName());
                if (field != null) {
                    MultifieldConstraint one = new MultifieldConstraint();
                    one.setName(c.getName());
                    one.addElement(false, field);
                    sequences.add(one);
                    all.add(one);
                    compiledOnly.add(one);
                }
                all.add(c);
            } else {
                all.add(c);
            }
        }
        int next = templ.getNumberOfSlots();
        for (MultifieldConstraint mc : sequences) {
            mc.setBase(next);
            List<MultifieldConstraint.Element> elements = mc.getElements();
            for (int idx = 0; idx < elements.size(); idx++) {
                for (Constraint ec : elements.get(idx).constraints()) {
                    ec.setColumn(next + idx);
                }
            }
            next += elements.size();
        }
        cond.expandConstraints(all, compiledOnly);
    }

    /** A constraint on one field: in a multislot it matches a list of one field. */
    private static boolean isSingleField(Constraint c) {
        if (c.getColumn() >= 0 || c instanceof MultifieldConstraint) {
            return false;
        }
        if (c instanceof BoundConstraint bc) {
            return !bc.isMultislot() && !bc.getIsObjectBinding();
        }
        return true;
    }

    /**
     * A query matches a multislot only whole, with $?var: it takes no sequence of fields and no
     * single-field constraint on a multislot (which never matched). A wildcard on a single-field
     * slot tests nothing.
     */
    private static void rejectMultifields(ObjectCondition cond) {
        for (Constraint c : cond.getConstraints()) {
            boolean multislot = cond.getTemplate().getSlot(c.getName()) instanceof MultiSlot;
            boolean rejected =
                    c instanceof MultifieldConstraint mc
                            ? multislot
                                    || mc.getElements().size() != 1
                                    || !mc.getElements().get(0).constraints().isEmpty()
                            : multislot && isSingleField(c);
            if (rejected) {
                throw new IllegalArgumentException(
                        "a query pattern takes multislot "
                                + c.getName()
                                + " only whole, as ("
                                + c.getName()
                                + " $?var); test the list instead");
            }
        }
    }

    public void compile(Condition condition, int position, Query query) {
        if (query instanceof GraphQuery graphQuery) {
            compile(condition, position, graphQuery);
        } else {
            ObjectCondition cond = (ObjectCondition) condition;
            QueryObjTypeNode queryOTN = queryCompiler.findQueryObjTypeNode(cond.getTemplate());

            if (queryOTN != null) {
                rejectMultifields(cond);
                // (slot ?y&~?x) with ?x from an earlier pattern is a join, as in a rule
                expandCrossPatternBindings(cond, query::getBinding, position);
                // a predicate joins only through a variable an earlier pattern bound: the
                // pattern's own variables test the fact and the parameters come from the query
                Map<String, Integer> local =
                        localVariables(
                                cond.getConstraints(), cond.getTemplate(), query::getBinding);
                java.util.function.Predicate<String> parameter =
                        query instanceof Defquery dq ? dq::isQueryParameter : name -> false;
                for (Constraint c : cond.getConstraints()) {
                    if (c instanceof PredicateConstraint pc) {
                        pc.setLocalVariables(local, parameter);
                    }
                }
                QueryBaseAlpha first = null;
                QueryBaseAlpha previous = null;
                QueryBaseAlpha current = null;
                Template templ = cond.getTemplate();

                Constraint[] constrs = cond.getConstraints();
                for (int idx = 0; idx < constrs.length; idx++) {
                    Constraint cnstr = constrs[idx];
                    if (cnstr instanceof LiteralConstraint literalConstraintValue) {
                        current =
                                queryCompiler.compileConstraint(
                                        literalConstraintValue, templ, query);
                    } else if (cnstr instanceof AndLiteralConstraint andLiteralConstraintValue) {
                        current =
                                queryCompiler.compileConstraint(
                                        andLiteralConstraintValue, templ, query);
                    } else if (cnstr instanceof OrLiteralConstraint orLiteralConstraintValue) {
                        current =
                                queryCompiler.compileConstraint(
                                        orLiteralConstraintValue, templ, query);
                    } else if (cnstr instanceof BoundConstraint boundConstraint) {
                        current =
                                queryCompiler.compileConstraint(
                                        boundConstraint, templ, query, position);
                    } else if (cnstr instanceof PredicateConstraint pcon) {
                        current = queryCompiler.compileConstraint(pcon, templ, query, position);
                    }
                    // we add the node to the previous
                    if (first == null) {
                        if (current != null) {
                            first = current;
                            previous = current;
                        }
                    } else if (current != null && current != previous) {
                        try {
                            previous.addSuccessorNode(current, queryCompiler.getEngine(), null);
                            // now set the previous to current
                            previous = current;
                        } catch (AssertException e) {
                            // send an event
                        }
                    }
                }
                if (first != null) {
                    try {
                        // Note: This differs from rules, since we do not share nodes for queries.
                        queryOTN.addSuccessorNode(first, queryCompiler.getEngine(), null);
                        cond.addNewAlphaNodes(first);
                    } catch (AssertException e) {
                    }
                }
            }
        }
    }

    public void compile(Condition condition, int position, GraphQuery query) {
        ObjectCondition cond = (ObjectCondition) condition;
        QueryObjTypeNode queryOTN = graphCompiler.findQueryObjTypeNode(cond.getTemplate());
        if (queryOTN != null) {
            rejectMultifields(cond);
            expandCrossPatternBindings(cond, query::getBinding, position);
            QueryBaseAlpha first = null;
            QueryBaseAlpha previous = null;
            QueryBaseAlpha current = null;
            Template templ = cond.getTemplate();

            Constraint[] constrs = cond.getConstraints();
            for (int idx = 0; idx < constrs.length; idx++) {
                Constraint cnstr = constrs[idx];
                if (cnstr instanceof LiteralConstraint) {
                    current =
                            graphCompiler.compileConstraint(
                                    (LiteralConstraint) cnstr, templ, query);
                } else if (cnstr instanceof AndLiteralConstraint) {
                    current =
                            graphCompiler.compileConstraint(
                                    (AndLiteralConstraint) cnstr, templ, query);
                } else if (cnstr instanceof OrLiteralConstraint) {
                    current =
                            graphCompiler.compileConstraint(
                                    (OrLiteralConstraint) cnstr, templ, query);
                } else if (cnstr instanceof BoundConstraint boundConstraintValue) {
                    current =
                            graphCompiler.compileConstraint(
                                    boundConstraintValue, templ, query, position);
                } else if (cnstr instanceof PredicateConstraint pcon) {
                    current = graphCompiler.compileConstraint(pcon, templ, query, position);
                }
                // we add the node to the previous
                if (first == null) {
                    if (current != null) {
                        first = current;
                        previous = current;
                    }
                } else if (current != null && current != previous) {
                    try {
                        previous.addSuccessorNode(current, graphCompiler.getEngine(), null);
                        previous = current;
                    } catch (AssertException e) {
                        // send an event
                    }
                }
            }
            if (first != null) {
                try {
                    // Note: This differs from rules, since we do not share nodes for queries.
                    queryOTN.addSuccessorNode(first, graphCompiler.getEngine(), null);
                    cond.addNewAlphaNodes(first);
                } catch (AssertException e) {
                }
            }
        }
    }

    /**
     * A chained binding such as (slot ?x&~?y) is an intra-fact comparison only when ?y is a slot of
     * the same pattern. When ?y was bound by an earlier pattern it is a join with that pattern, so
     * it becomes an ordinary (negated) bound constraint on the slot.
     */
    private void expandCrossPatternBindings(ObjectCondition cond, Rule rule, int position) {
        expandCrossPatternBindings(cond, rule::getBinding, position);
    }

    private static void expandCrossPatternBindings(
            ObjectCondition cond,
            java.util.function.Function<String, Binding> bindings,
            int position) {
        for (Constraint c : cond.getConstraints()) {
            if (c instanceof BoundConstraint bc && bc.hasIntraFactJoin()) {
                java.util.List<BoundConstraint> sameFact = new java.util.ArrayList<>();
                for (BoundConstraint other : bc.getIntraFactJoins()) {
                    Binding bound = bindings.apply(other.getVariableName());
                    if (bound != null && bound.getLeftRow() != position) {
                        BoundConstraint join = new BoundConstraint();
                        join.setName(bc.getName());
                        join.setColumn(bc.getColumn());
                        join.setValue(other.getVariableName());
                        join.setNegated(other.getNegated());
                        cond.addConstraint(join);
                    } else {
                        sameFact.add(other);
                    }
                }
                bc.setIntraFactJoins(sameFact);
            }
        }
    }

    /**
     * For now just attach the node and don't bother with node sharing
     *
     * @param existing - an existing node in the network. it may be an ObjectTypeNode or AlphaNode
     * @param alpha
     */
    public void attachAlphaNode(BaseAlpha existing, BaseAlpha alpha, Condition cond) {
        if (alpha != null) {
            try {
                BaseAlpha share = null;
                share = shareAlphaNode(existing, alpha);
                if (share == null) {
                    existing.addSuccessorNode(
                            alpha, ruleCompiler.getEngine(), ruleCompiler.getMemory());
                    // if the node isn't shared, we add the node to the Condition
                    // object the node belongs to.
                    cond.addNewAlphaNodes(alpha);
                } else if (existing != alpha) {
                    // the node is shared, so instead of adding the new node,
                    // we add the existing node
                    share.incrementUseCount();
                    cond.addNode(share);
                    ruleCompiler.getMemory().removeAlphaMemory(alpha);
                    if (alpha.successorCount() == 1
                            && alpha.getSuccessorNodes()[0] instanceof BaseAlpha) {
                        // get the next node from the new AlphaNode
                        BaseAlpha nnext = (BaseAlpha) alpha.getSuccessorNodes()[0];
                        attachAlphaNode(share, nnext, cond);
                    }
                }
            } catch (AssertException e) {
                // send an event with the correct error
                CompileEvent ce = new CompileEvent(this, CompileEvent.Kind.ADD_NODE_ERROR);
                ce.setMessage(alpha.toPPString());
                ruleCompiler.notifyListener(ce);
            }
        }
    }

    /**
     * Implementation will get the hashString from each node and compare them
     *
     * @param otn
     * @param alpha
     * @return
     */
    private BaseAlpha shareAlphaNode(BaseAlpha existing, BaseAlpha alpha) {
        Object[] scc = existing.getSuccessorNodes();
        for (int idx = 0; idx < scc.length; idx++) {
            Object next = scc[idx];
            if (next instanceof BaseAlpha baseAlpha) {
                // the same test in the same kind of node: a memoryless node (remember-alpha
                // FALSE) and one with a memory are not interchangeable, since only the second
                // can replay its facts to a new successor
                if (baseAlpha.getClass() == alpha.getClass()
                        && baseAlpha.hashString().equals(alpha.hashString())) {
                    return baseAlpha;
                }
            }
        }
        return null;
    }

    public void compileFirstJoin(Condition condition, Rule rule) throws AssertException {
        ObjectCondition cond = (ObjectCondition) condition;
        ObjectTypeNode otn = ruleCompiler.findObjectTypeNode(cond.getTemplateName());
        // the LeftInputAdapterNode is the first node to propogate to
        // the first joinNode of the rule
        LIANode node = new LIANode(ruleCompiler.getEngine().nextNodeId());
        // if the condition doesn't have any nodes, we want to add it to
        // the objectType node if one doesn't already exist.
        // otherwise we add it to the last AlphaNode
        if (cond.getNodes().size() == 0) {
            // try to find the existing LIANode for the given ObjectTypeNode
            // if we don't do this, we end up with multiple LIANodes
            // descending directly from the ObjectTypeNode
            LIANode existingLIANode = ruleCompiler.findLIANode(otn);
            if (existingLIANode == null) {
                otn.addSuccessorNode(node, ruleCompiler.getEngine(), ruleCompiler.getMemory());
                cond.addNode(node);
            } else {
                existingLIANode.incrementUseCount();
                cond.addNode(existingLIANode);
            }
        } else {
            // add the LeftInputAdapterNode to the last alphaNode
            // In the case of node sharing, the LIANode could be the last
            // alphaNode, so we have to check and only add the node to
            // the condition if it isn't a LIANode
            BaseAlpha old = (BaseAlpha) cond.getLastNode();
            // if the last node of condition has a LIANode successor,
            // the LIANode should be shared with the new CE followed by another CE.
            // Houzhanbin,10/16/2007
            BaseNode[] successors = (BaseNode[]) old.getSuccessorNodes();
            for (int i = 0; i < successors.length; i++) {
                if (successors[i] instanceof LIANode) {
                    cond.addNode(successors[i]);
                    return;
                }
            }

            if (!(old instanceof LIANode)) {
                old.addSuccessorNode(node, ruleCompiler.getEngine(), ruleCompiler.getMemory());
                cond.addNode(node);
            }
        }
    }

    public void compileFirstJoin(Condition condition, Query query) throws AssertException {
        if (query instanceof GraphQuery graphQueryValue) {
            compileFirstJoin(condition, graphQueryValue);
        } else {
            Defquery dquery = (Defquery) query;
            ObjectCondition cond = (ObjectCondition) condition;
            Template template = this.queryCompiler.getEngine().findTemplate(cond.getTemplateName());
            QueryObjTypeNode queryotn = dquery.getQueryRootNode().findQueryObjTypeNode(template);

            QueryLIANode node = new QueryLIANode(queryCompiler.getEngine().nextNodeId());
            // if the condition doesn't have any nodes, we want to add it to
            // the objectType node if one doesn't already exist.
            // otherwise we add it to the last AlphaNode
            if (cond.getNodes().size() == 0) {
                // try to find the existing LIANode for the given ObjectTypeNode
                // if we don't do this, we end up with multiple LIANodes
                // descending directly from the ObjectTypeNode
                QueryLIANode existingLIANode = queryCompiler.findQueryLIANode(queryotn);
                if (existingLIANode == null) {
                    queryotn.addSuccessorNode(node, queryCompiler.getEngine(), null);
                    cond.addNode(node);
                } else {
                    existingLIANode.incrementUseCount();
                    cond.addNode(existingLIANode);
                }
            } else {
                // add the LeftInputAdapterNode to the last alphaNode
                // In the case of node sharing, the LIANode could be the last
                // alphaNode, so we have to check and only add the node to
                // the condition if it isn't a LIANode
                QueryBaseAlphaCondition old = (QueryBaseAlphaCondition) cond.getLastNode();
                // if the last node of condition has a LIANode successor,
                // the LIANode should be shared with the new CE followed by another CE.
                // Houzhanbin,10/16/2007
                BaseNode[] successors = (BaseNode[]) old.getSuccessorNodes();
                for (int i = 0; i < successors.length; i++) {
                    if (successors[i] instanceof LIANode) {
                        cond.addNode(successors[i]);
                        return;
                    }
                }
                old.addSuccessorNode(node, queryCompiler.getEngine(), null);
                cond.addNode(node);
            }
        }
    }

    public void compileFirstJoin(Condition condition, GraphQuery query) throws AssertException {
        ObjectCondition cond = (ObjectCondition) condition;
        Template template = this.graphCompiler.getEngine().findTemplate(cond.getTemplateName());
        QueryObjTypeNode queryotn = this.graphCompiler.findQueryObjTypeNode(template);

        QueryLIANode node = new QueryLIANode(graphCompiler.getEngine().nextNodeId());
        if (cond.getNodes().size() == 0) {

            QueryLIANode existingLIANode = graphCompiler.findQueryLIANode(queryotn);
            if (existingLIANode == null) {
                queryotn.addSuccessorNode(node, graphCompiler.getEngine(), null);
                cond.addNode(node);
            } else {
                existingLIANode.incrementUseCount();
                cond.addNode(existingLIANode);
            }
        } else {
            // add the LeftInputAdapterNode to the last alphaNode
            // In the case of node sharing, the LIANode could be the last
            // alphaNode, so we have to check and only add the node to
            // the condition if it isn't a LIANode
            QueryBaseAlphaCondition old = (QueryBaseAlphaCondition) cond.getLastNode();
            // if the last node of condition has a LIANode successor,
            // the LIANode should be shared with the new CE followed by another CE.
            // Houzhanbin,10/16/2007
            BaseNode[] successors = (BaseNode[]) old.getSuccessorNodes();
            for (int i = 0; i < successors.length; i++) {
                if (successors[i] instanceof LIANode) {
                    cond.addNode(successors[i]);
                    return;
                }
            }
            old.addSuccessorNode(node, graphCompiler.getEngine(), null);
            cond.addNode(node);
        }
    }

    /** method compiles ObjectConditions, which include NOTCE */
    public BaseJoin compileJoin(
            Condition condition, int position, Rule rule, Condition previousCond) {

        Binding[] binds = getBindings(condition, rule, position);
        ObjectCondition oc = (ObjectCondition) condition;
        BaseJoin joinNode = null;
        // deal with the CE which is not NOT CE.
        if (!oc.getNegated()) {
            if (binds.length > 0 && oc.isHasPredicateJoin()) {
                joinNode = new PredicateBNode(ruleCompiler.getEngine().nextNodeId());
            } else if (binds.length > 0 && oc.isHasNotEqual()) {
                joinNode = new HashedNotEqBNode(ruleCompiler.getEngine().nextNodeId());
            } else if (binds.length > 0) {
                joinNode = new HashedEqBNode(ruleCompiler.getEngine().nextNodeId());
            } else if (binds.length == 0) {
                joinNode = new ZJBetaNode(ruleCompiler.getEngine().nextNodeId());
            }
        }

        // deal with the CE which is NOT CE.
        if (oc.getNegated()) {
            if (binds.length > 0 && oc.isHasPredicateJoin()) {
                joinNode = new NotJoin(ruleCompiler.getEngine().nextNodeId());
            } else if (oc.isHasNotEqual()) {
                joinNode = new HashedNotEqNJoin(ruleCompiler.getEngine().nextNodeId());
            } else {
                joinNode = new HashedEqNJoin(ruleCompiler.getEngine().nextNodeId());
            }
        }

        joinNode.setBindings(binds);
        return joinNode;
    }

    public QueryBaseJoin compileJoin(
            Condition condition, int position, Query query, Condition previousCond) {
        if (query instanceof GraphQuery) {
            return compileJoin(condition, position, (GraphQuery) query, previousCond);
        } else {
            Binding[] binds = getBindings(condition, query, position);
            ObjectCondition oc = (ObjectCondition) condition;
            QueryBaseJoin joinNode = null;
            // deal with the CE which is not NOT CE.
            if (!oc.getNegated()) {
                if (binds.length > 0 && oc.isHasPredicateJoin()) {
                    joinNode = new QueryFuncJoin(queryCompiler.getEngine().nextNodeId());
                } else if (binds.length > 0 && oc.isHasNotEqual()) {
                    joinNode = new QueryHashedNeqJoin(queryCompiler.getEngine().nextNodeId());
                } else if (binds.length > 0) {
                    joinNode = new QueryHashedEqJoin(queryCompiler.getEngine().nextNodeId());
                } else if (binds.length == 0) {
                    joinNode = new QueryZeroJoin(queryCompiler.getEngine().nextNodeId());
                }
            }

            // deal with the CE which is NOT CE.
            if (oc.getNegated()) {
                if (binds.length > 0 && oc.isHasPredicateJoin()) {
                    joinNode = new QueryNotJoin(queryCompiler.getEngine().nextNodeId());
                } else if (oc.isHasNotEqual()) {
                    joinNode = new QueryHashedNeqNot(queryCompiler.getEngine().nextNodeId());
                } else {
                    joinNode = new QueryHashedEqNot(queryCompiler.getEngine().nextNodeId());
                }
            }

            joinNode.setBindings(binds);
            return joinNode;
        }
    }

    public QueryBaseJoin compileJoin(
            Condition condition, int position, GraphQuery query, Condition previousCond) {
        Binding[] binds = getBindings(condition, query, position);
        ObjectCondition oc = (ObjectCondition) condition;
        QueryBaseJoin joinNode = null;
        // deal with the CE which is not NOT CE.
        if (!oc.getNegated()) {
            if (binds.length > 0 && oc.isHasPredicateJoin()) {
                joinNode = new QueryFuncJoin(graphCompiler.getEngine().nextNodeId());
            } else if (binds.length > 0 && oc.isHasNotEqual()) {
                joinNode = new QueryHashedNeqJoin(graphCompiler.getEngine().nextNodeId());
            } else if (binds.length > 0) {
                joinNode = new QueryHashedEqJoin(graphCompiler.getEngine().nextNodeId());
            } else if (binds.length == 0) {
                joinNode = new QueryZeroJoin(graphCompiler.getEngine().nextNodeId());
            }
        }

        // deal with the CE which is NOT CE.
        if (oc.getNegated()) {
            if (binds.length > 0 && oc.isHasPredicateJoin()) {
                joinNode = new QueryNotJoin(graphCompiler.getEngine().nextNodeId());
            } else if (oc.isHasNotEqual()) {
                joinNode = new QueryHashedNeqNot(graphCompiler.getEngine().nextNodeId());
            } else {
                joinNode = new QueryHashedEqNot(graphCompiler.getEngine().nextNodeId());
            }
        }

        joinNode.setBindings(binds);
        return joinNode;
    }

    @Override
    ObjectCondition getObjectCondition(Condition condition) {
        return (ObjectCondition) condition;
    }

    public void compileSingleCE(Rule rule) throws AssertException {
        Condition[] conds = rule.getConditions();
        ObjectCondition oc = (ObjectCondition) conds[0];
        if (oc.getNegated()) {
            // the ObjectCondition is negated, so we need to
            // handle it appropriate. This means we need to
            // add a LIANode to _IntialFact and attach a NOTNode
            // to the LIANode.
            ObjectTypeNode otn =
                    this.ruleCompiler.getInputnodes().get(ruleCompiler.getEngine().getInitFact());
            LIANode lianode = ruleCompiler.findLIANode(otn);
            NotJoinFrst njoin = new NotJoinFrst(ruleCompiler.getEngine().nextNodeId());
            njoin.setBindings(new Binding[0]);
            ruleCompiler.attachJoinNode(lianode, njoin);
            // add the join to the rule object
            rule.addJoinNode(njoin);
            // the right input: the pattern's last alpha node, or the template's node when the
            // pattern tests nothing, (not (b (x ?y))) or (not (b))
            BaseNode right =
                    oc.getNodes().size() > 0
                            ? oc.getLastNode()
                            : ruleCompiler.findObjectTypeNode(oc.getTemplateName());
            ruleCompiler.attachJoinNode(right, njoin);
        } else if (oc.getNodes().size() == 0) {
            // this means the rule has a binding, but no conditions
            ObjectTypeNode otn = ruleCompiler.findObjectTypeNode(oc.getTemplateName());
            LIANode lianode = new LIANode(ruleCompiler.getEngine().nextNodeId());
            otn.addSuccessorNode(lianode, ruleCompiler.getEngine(), ruleCompiler.getMemory());
            rule.getConditions()[0].addNode(lianode);
        }
    }

    public void compileSingleCE(Query query) throws AssertException {
        Condition[] conds = query.getConditions();
        ObjectCondition oc = (ObjectCondition) conds[0];
        Defquery dquery = (Defquery) query;
        if (oc.getNegated()) {
            Template template =
                    this.queryCompiler
                            .getEngine()
                            .findTemplate(queryCompiler.getEngine().getInitFact().getName());
            QueryObjTypeNode queryotn = dquery.getQueryRootNode().findQueryObjTypeNode(template);
            QueryLIANode querylianode = queryCompiler.findQueryLIANode(queryotn);

            QueryNotJoinFrst njoin = new QueryNotJoinFrst(queryCompiler.getEngine().nextNodeId());
            njoin.setBindings(new Binding[0]);
            querylianode.addSuccessorNode(njoin, queryCompiler.getEngine(), null);
            // add the join to the rule object
            query.addJoinNode(njoin);
            oc.getLastNode().addSuccessorNode(njoin, queryCompiler.getEngine(), null);
        } else if (oc.getNodes().size() == 0) {
            // the pattern tests nothing, (g (name ?n)): every fact of its template matches (it
            // used to look for the initial fact's node and throw)
            QueryObjTypeNode queryotn =
                    dquery.getQueryRootNode().findQueryObjTypeNode(oc.getTemplate());
            // this means the rule has a binding, but no conditions
            QueryLIANode lianode = new QueryLIANode(queryCompiler.getEngine().nextNodeId());
            queryotn.addSuccessorNode(lianode, queryCompiler.getEngine(), null);
            query.getConditions()[0].addNode(lianode);
        } else {

        }
    }
}
