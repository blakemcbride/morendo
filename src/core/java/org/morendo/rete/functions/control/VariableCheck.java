package org.morendo.rete.functions.control;

import org.morendo.rete.BaseSlot;
import org.morendo.rete.BoundParam;
import org.morendo.rete.Deffact;
import org.morendo.rete.FunctionParam2;
import org.morendo.rete.Slot;
import org.morendo.rete.SlotParam;
import org.morendo.rete.ValueParam;
import org.morendo.rete.functions.FactSetTemplate;
import org.morendo.rete.functions.ShellFunction;
import org.morendo.rule.FunctionAction;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Checks the variables of a deffunction's body or a rule's actions when they are defined, as CLIPS
 * does: a variable that is read must be a parameter (a variable of the rule's patterns), be given a
 * value by a {@code bind} somewhere in the body, or be the variable of a loop or fact-set query
 * around the place; and a loop's variable may not be given another value inside the loop. Both were
 * found only when the line ran.
 */
public final class VariableCheck {

    private static final Set<String> QUERIES =
            Set.of(
                    "any-factp",
                    "find-fact",
                    "find-all-facts",
                    "do-for-fact",
                    "do-for-all-facts",
                    "delayed-do-for-all-facts");

    private final Predicate<String> known;

    /** The variables a bind gives a value, anywhere in the body. */
    private final Set<String> bound = new HashSet<>();

    /** The variables of the loops and queries around the place being looked at. */
    private final List<String> scoped = new ArrayList<>();

    /** Those of them that are loop variables, which a bind may not change. */
    private final List<String> loops = new ArrayList<>();

    private String problem = null;

    private VariableCheck(Predicate<String> known) {
        this.known = known;
    }

    /**
     * What is wrong with the variables of the body, or null.
     *
     * @param body anything the parser makes for calls and their arguments
     * @param known the variables that have a value before the body runs
     */
    public static String check(Object body, Predicate<String> known) {
        VariableCheck check = new VariableCheck(known);
        check.binds(body);
        check.visit(body);
        return check.problem;
    }

    private static String target(Object[] params) {
        if (params != null && params.length > 0) {
            if (params[0] instanceof ValueParam name && name.getValue() != null) {
                String text = String.valueOf(name.getValue());
                return text.startsWith("?") ? text.substring(1) : text;
            } else if (params[0] instanceof BoundParam variable) {
                return variable.getVariableName();
            }
        }
        return null;
    }

    /** True for the (?i 1 10) or (?x list) that opens a loop-for-count or progn$. */
    private static boolean isSpec(Object[] params) {
        return params != null
                && params.length > 0
                && params[0] instanceof FunctionParam2 spec
                && "bind".equals(spec.getFunctionName());
    }

    private void binds(Object item) {
        new Walk() {
            @Override
            void call(String name, Object[] params) {
                int from = 0;
                if ("bind".equals(name)) {
                    String variable = target(params);
                    if (variable != null) {
                        VariableCheck.this.bound.add(variable);
                    }
                    from = 1;
                } else if (("loop-for-count".equals(name) || "progn$".equals(name))
                        && isSpec(params)) {
                    // the loop's own variable is no bind
                    Object[] spec = ((FunctionParam2) params[0]).getParameters();
                    for (int idx = 1; spec != null && idx < spec.length; idx++) {
                        walk(spec[idx]);
                    }
                    from = 1;
                }
                for (int idx = from; params != null && idx < params.length; idx++) {
                    walk(params[idx]);
                }
            }
        }.walk(item);
    }

    private void visit(Object item) {
        new Walk() {
            @Override
            void call(String name, Object[] params) {
                if (params == null) {
                    return;
                }
                List<String> own = new ArrayList<>();
                boolean loop = true;
                int from = 0;
                if ("bind".equals(name)) {
                    String variable = target(params);
                    if (variable != null && VariableCheck.this.loops.contains(variable)) {
                        fail("the loop variable ?" + variable + " cannot be given another value");
                    }
                    from = 1;
                } else if (("loop-for-count".equals(name) || "progn$".equals(name))
                        && isSpec(params)) {
                    Object[] spec = ((FunctionParam2) params[0]).getParameters();
                    for (int idx = 1; spec != null && idx < spec.length; idx++) {
                        walk(spec[idx]);
                    }
                    String variable = target(spec);
                    if (variable != null) {
                        own.add(variable);
                        if ("progn$".equals(name)) {
                            own.add(variable + "-index");
                        }
                    }
                    from = 1;
                } else if ("foreach".equals(name) && params.length >= 2) {
                    walk(params[1]);
                    String variable = target(params);
                    if (variable != null) {
                        own.add(variable);
                        own.add(variable + "-index");
                    }
                    from = 2;
                } else if (QUERIES.contains(name)
                        && params.length > 0
                        && params[0] instanceof ValueParam sets
                        && sets.getValue() instanceof List<?> list) {
                    for (Object set : list) {
                        if (set instanceof FactSetTemplate template) {
                            own.add(template.variable());
                        }
                    }
                    loop = false;
                    from = 1;
                }
                VariableCheck.this.scoped.addAll(own);
                if (loop) {
                    VariableCheck.this.loops.addAll(own);
                }
                for (int idx = from; idx < params.length; idx++) {
                    walk(params[idx]);
                }
                for (String variable : own) {
                    VariableCheck.this.scoped.remove(variable);
                    if (loop) {
                        VariableCheck.this.loops.remove(variable);
                    }
                }
            }

            @Override
            void variable(String name) {
                if (!name.startsWith("*")
                        && !VariableCheck.this.bound.contains(name)
                        && !VariableCheck.this.scoped.contains(name)
                        && !VariableCheck.this.known.test(name)) {
                    fail("variable ?" + name + " is unbound");
                }
            }
        }.walk(item);
    }

    private void fail(String message) {
        if (this.problem == null) {
            this.problem = message;
        }
    }

    /** A walk over what the parser makes: calls with their arguments, and the variables read. */
    private abstract static class Walk {

        abstract void call(String name, Object[] params);

        void variable(String name) {}

        void walk(Object item) {
            if (item instanceof FunctionParam2 call) {
                call(call.getFunctionName(), call.getParameters());
            } else if (item instanceof ShellFunction call) {
                call(call.getName(), call.getParameters());
            } else if (item instanceof FunctionAction action) {
                if (action.getParameters() != null) {
                    call(action.getFunctionName(), action.getParameters());
                } else {
                    walk(action.getFunction());
                }
            } else if (item instanceof BoundParam read) {
                variable(read.getVariableName());
            } else if (item instanceof Object[] several) {
                for (Object one : several) {
                    walk(one);
                }
            } else if (item instanceof List<?> several) {
                for (Object one : several) {
                    walk(one);
                }
            } else if (item instanceof ValueParam value) {
                walk(value.getValue());
            } else if (item instanceof SlotParam slot) {
                walk(slot.getSlotValue());
            } else if (item instanceof Slot slot) {
                walk(slot.getValue());
            } else if (item instanceof Deffact fact) {
                for (BaseSlot slot : fact.getDeftemplate().getAllSlots()) {
                    walk(fact.getSlotValue(slot.getId()));
                }
            }
        }
    }
}
