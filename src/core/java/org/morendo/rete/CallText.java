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

import java.util.List;

/**
 * The text of a function call as it is written in a rule, made from its name and its arguments. No
 * argument is evaluated: printing a rule, a node or a constraint runs nothing.
 */
public final class CallText {

    private CallText() {}

    public static String of(String function, Parameter[] params) {
        StringBuilder buf = new StringBuilder("(").append(function);
        if (params != null) {
            for (int idx = 0; idx < params.length; idx++) {
                buf.append(' ');
                if (idx == 0 && "bind".equals(function) && params[0] instanceof ValueParam name) {
                    buf.append('?').append(name.getValue());
                } else if (idx + 1 < params.length && isSlots(params[idx + 1])) {
                    // a fact to assert: the template's name and its slots
                    buf.append('(').append(((ValueParam) params[idx]).getValue());
                    for (Object slot : (Object[]) params[++idx].getValue()) {
                        buf.append(' ').append(slot((BaseSlot) slot));
                    }
                    buf.append(')');
                } else if (idx == 0 && isLoop(function) && params[0] instanceof FunctionParam2 c) {
                    // (?i 1 10) is kept as a bind call
                    buf.append(of(c.getFunctionName(), c.getParameters()).replace("(bind ?", "(?"));
                } else {
                    buf.append(of(params[idx]));
                }
            }
        }
        return buf.append(')').toString();
    }

    /** An argument as written: a call is printed, a string quoted. */
    public static String of(Object value) {
        return switch (value) {
            case FunctionParam2 call -> of(call.getFunctionName(), call.getParameters());
            case BoundParam variable -> variable.toPPString();
            case SlotParam slot -> slot(slot.getSlotValue());
            case ValueParam literal -> of(literal.getValue());
            case Deffact fact -> fact(fact);
            case List<?> list -> "(" + join(list.toArray()) + ")";
            case Object[] list -> join(list);
            case null, default -> ConversionUtils.formatSlot(value);
        };
    }

    private static String join(Object[] values) {
        StringBuilder buf = new StringBuilder();
        for (Object value : values) {
            buf.append(buf.isEmpty() ? "" : " ").append(of(value));
        }
        return buf.toString();
    }

    private static String slot(BaseSlot slot) {
        String value = of(slot.value);
        return "(" + slot.getName() + (value.isEmpty() ? "" : " " + value) + ")";
    }

    private static String fact(Deffact fact) {
        StringBuilder buf = new StringBuilder("(").append(fact.getDeftemplate().getName());
        for (BaseSlot slot : fact.slots) {
            buf.append(' ').append(slot(slot));
        }
        return buf.append(')').toString();
    }

    private static boolean isLoop(String function) {
        return switch (function) {
            case "loop-for-count", "foreach", "progn$" -> true;
            default -> false;
        };
    }

    private static boolean isSlots(Parameter param) {
        if (!(param instanceof ValueParam literal
                && literal.getValue() instanceof Object[] slots)) {
            return false;
        }
        for (Object slot : slots) {
            if (!(slot instanceof BaseSlot)) {
                return false;
            }
        }
        return true;
    }
}
