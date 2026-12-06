package org.morendo.rule.util;

import org.morendo.rete.BaseSlot;
import org.morendo.rete.Rete;
import org.morendo.rule.Condition;
import org.morendo.rule.Constraint;
import org.morendo.rule.Defrule;
import org.morendo.rule.ObjectCondition;

import java.util.HashSet;
import java.util.Set;

public class PartialMatchCalculation {

    public PartialMatchCalculation() {
        super();
    }

    /**
     * The product, over the rule's patterns, of the distinct counts of the slots each constrains; a
     * slot with no count set is taken as 1. {@code Long.MAX_VALUE} when there are more.
     */
    public long calculatePartialMatchCost(Rete engine, Defrule r) {
        long totalcost = 1;
        for (Condition condition : r.getConditions()) {
            if (condition instanceof ObjectCondition oc) {
                long cost = 1;
                // each slot once: the fields of a list pattern are constraints of their own; a
                // fact address, ?f <-, is not a slot
                Set<String> slots = new HashSet<>();
                for (Constraint constraint : oc.getConstraints()) {
                    BaseSlot slot = oc.getTemplate().getSlot(constraint.getName());
                    if (slot != null && slots.add(slot.getName()) && slot.getDistinctCount() > 0) {
                        cost = multiply(cost, slot.getDistinctCount());
                    }
                }
                oc.setPartialMatchCount(cost);
                totalcost = multiply(totalcost, cost);
            }
        }
        return totalcost;
    }

    private static long multiply(long a, long b) {
        return a > Long.MAX_VALUE / b ? Long.MAX_VALUE : a * b;
    }
}
