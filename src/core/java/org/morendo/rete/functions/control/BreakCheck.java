package org.morendo.rete.functions.control;

import org.morendo.rete.BaseSlot;
import org.morendo.rete.Deffact;
import org.morendo.rete.FunctionParam2;
import org.morendo.rete.Slot;
import org.morendo.rete.SlotParam;
import org.morendo.rete.ValueParam;
import org.morendo.rete.functions.ShellFunction;
import org.morendo.rule.FunctionAction;

import java.util.List;
import java.util.Set;

/**
 * Finds a {@code break} that no loop encloses, in the body of a deffunction or the actions of a
 * rule when they are defined. CLIPS refuses such a definition; found only when the line ran, the
 * mistake stayed in a branch until the day it was taken.
 */
public final class BreakCheck {

    /** What the definition is refused with. */
    public static final String MESSAGE = "break: not inside a loop";

    /** The functions whose arguments a break may stand in: they catch it. */
    private static final Set<String> LOOPS =
            Set.of(
                    "while",
                    "loop-for-count",
                    "foreach",
                    "progn$",
                    "any-factp",
                    "find-fact",
                    "find-all-facts",
                    "do-for-fact",
                    "do-for-all-facts",
                    "delayed-do-for-all-facts");

    private BreakCheck() {}

    /**
     * Whether the item, anything the parser makes for a call or its arguments, has such a break.
     */
    public static boolean hasStrayBreak(Object item) {
        if (item instanceof FunctionParam2 call) {
            return stray(call.getFunctionName(), call.getParameters());
        } else if (item instanceof ShellFunction call) {
            return stray(call.getName(), call.getParameters());
        } else if (item instanceof FunctionAction action) {
            return action.getParameters() != null
                    ? stray(action.getFunctionName(), action.getParameters())
                    : hasStrayBreak(action.getFunction());
        } else if (item instanceof Object[] several) {
            for (Object one : several) {
                if (hasStrayBreak(one)) {
                    return true;
                }
            }
        } else if (item instanceof List<?> several) {
            for (Object one : several) {
                if (hasStrayBreak(one)) {
                    return true;
                }
            }
        } else if (item instanceof ValueParam value) {
            return hasStrayBreak(value.getValue());
        } else if (item instanceof SlotParam slot) {
            return hasStrayBreak(slot.getSlotValue());
        } else if (item instanceof Slot slot) {
            return hasStrayBreak(slot.getValue());
        } else if (item instanceof Deffact fact) {
            for (BaseSlot slot : fact.getDeftemplate().getAllSlots()) {
                if (hasStrayBreak(fact.getSlotValue(slot.getId()))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean stray(String name, Object parameters) {
        if (BreakFunction.BREAK.equals(name)) {
            return true;
        }
        return !LOOPS.contains(name) && hasStrayBreak(parameters);
    }
}
