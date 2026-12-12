/*
 * Copyright 2026 Blake McBride
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.rete;

import org.morendo.parser.clips.CLIPSParser;
import org.morendo.parser.clips.ParseException;
import org.morendo.parser.clips.TokenMgrError;
import org.morendo.rete.functions.DeffunctionFunction;
import org.morendo.rete.functions.FactSetTemplate;
import org.morendo.rete.functions.ShellFunction;
import org.morendo.rete.util.IOUtilities;
import org.morendo.rule.AndCondition;
import org.morendo.rule.BoundConstraint;
import org.morendo.rule.Condition;
import org.morendo.rule.Constraint;
import org.morendo.rule.CubeQueryCondition;
import org.morendo.rule.ForallCondition;
import org.morendo.rule.FunctionAction;
import org.morendo.rule.NotAndCondition;
import org.morendo.rule.ObjectCondition;
import org.morendo.rule.OrCondition;
import org.morendo.rule.Query;
import org.morendo.rule.Rule;
import org.morendo.rule.TestCondition;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The fact names CLIPS source uses and the slots it mentions for each, from which the templates
 * nobody wrote are made ({@link RuleBase#deriveTemplates}, the {@code derive-templates} function).
 *
 * <p>The source is read without being loaded: its patterns (inside {@code not}, {@code exists},
 * {@code or}, {@code forall} and {@code (not (and ...))} too), the facts of {@code assert}, {@code
 * assert-temporal} and {@code deffacts}, the slots a {@code modify} or {@code duplicate} gives a
 * fact that a pattern of the same rule bound, the queries, and the bodies of functions are looked
 * through, at any depth. Only what the parser itself depends on is run, in the engine given for
 * that: templates, modules, functions, Java classes, and the globals and top-level variables whose
 * value is a literal or computed with {@code str-cat} and the like (a file name for {@code batch}).
 */
public final class TemplateUsage {

    /** What the scanning engine runs, because what is parsed afterwards may depend on it. */
    private static final Set<String> RUN =
            Set.of(
                    "deftemplate",
                    "defmodule",
                    "defglobal",
                    "defclass",
                    "bind",
                    "import",
                    "load-function",
                    "load-function-group",
                    "load-measure",
                    "load-measure-group");

    /** What gives a variable a value; run only when the value is {@link #isPlain plain}. */
    private static final Set<String> VALUES = Set.of("defglobal", "bind");

    /** The calls a value may be made of and still be run while scanning: they change nothing. */
    private static final Set<String> PURE =
            Set.of("str-cat", "sym-cat", "create$", "+", "-", "*", "/");

    /** Names in an assert-temporal that are not slots of the fact's template. */
    private static final Set<String> TEMPORAL =
            Set.of(
                    TemporalFact.EFFECTIVE,
                    TemporalFact.EXPIRATION,
                    TemporalFact.SERVICE_TYPE,
                    TemporalFact.SOURCE,
                    TemporalFact.VALIDITY);

    /** Fact name to slot names, both in the order they were first met. */
    private final Map<String, Set<String>> slots = new LinkedHashMap<>();

    /**
     * Reads CLIPS source and notes the fact names and slots it uses.
     *
     * @param scratch an engine to parse with, which runs the source's templates, modules, globals,
     *     functions and class declarations and nothing else of it
     * @param origin where the source is from, for the message
     * @throws IllegalArgumentException for source that does not parse
     */
    public void scan(Rete scratch, byte[] source, String origin) {
        scan(scratch, source, origin, 0);
    }

    private void scan(Rete scratch, byte[] source, String origin, int depth) {
        CLIPSParser parser = new CLIPSParser(scratch, new ByteArrayInputStream(source));
        try {
            Object expression;
            while ((expression = parser.basicExpr()) != null) {
                collect(expression, new HashMap<>());
                run(scratch, expression, depth);
            }
        } catch (ParseException | TokenMgrError e) {
            throw new IllegalArgumentException(origin + ": " + e.getMessage(), e);
        }
    }

    /** Runs what later source may need to parse; a failure is left for the real load to report. */
    private void run(Rete scratch, Object expression, int depth) {
        if (!(expression instanceof Function function)) {
            return;
        }
        try {
            if (function instanceof DeffunctionFunction || RUN.contains(function.getName())) {
                if (VALUES.contains(function.getName())
                        && !(function instanceof ShellFunction call
                                && isPlain(call.getParameters()))) {
                    // (bind ?z (save-facts "x.txt")) wrote the file while the source was only
                    // being read
                    return;
                }
                function.executeFunction(scratch, null);
            } else if ("batch".equals(function.getName())
                    && function instanceof ShellFunction batch
                    && batch.getParameters() != null
                    && depth < 20) {
                for (Parameter file : batch.getParameters()) {
                    String location = String.valueOf(file.getValue(scratch, ValueType.STRING));
                    try (InputStream in = IOUtilities.open(location)) {
                        scan(scratch, in.readAllBytes(), location, depth + 1);
                    } catch (IOException e) {
                        // the batch itself says so when the source is loaded
                    }
                }
            }
        } catch (RuntimeException e) {
            // reported when the source is loaded
        }
    }

    /** Literals, variables and calls that only compute: what scanning may evaluate. */
    private static boolean isPlain(Parameter[] params) {
        if (params == null) {
            return true;
        }
        for (Parameter param : params) {
            if (param instanceof FunctionParam2 call) {
                if (!PURE.contains(call.getFunctionName()) || !isPlain(call.getParameters())) {
                    return false;
                }
            } else if (!(param instanceof ValueParam || param instanceof BoundParam)) {
                return false;
            }
        }
        return true;
    }

    /** The fact names met so far. */
    public Set<String> names() {
        return java.util.Collections.unmodifiableSet(this.slots.keySet());
    }

    /**
     * A deftemplate for each fact name met that the engine has no template for, with a single-field
     * slot for every slot met and for each extra one. Empty when there is none to make. A name
     * written with a module ({@code MOD::name}) is left out.
     *
     * @param known the engine whose templates count as defined
     * @param extraSlots slots every derived template gets besides its own
     */
    public String deftemplates(Rete known, String... extraSlots) {
        return deftemplates(name -> known.findTemplate(name) != null, extraSlots);
    }

    /**
     * As {@link #deftemplates(Rete, String...)}, for any test of what is defined.
     *
     * @param defined whether a fact name has a template already
     */
    public String deftemplates(java.util.function.Predicate<String> defined, String... extraSlots) {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, Set<String>> entry : this.slots.entrySet()) {
            String name = entry.getKey();
            // (initial-fact) is CLIPS's name for a fact Morendo has no pattern for: with a
            // template of that name the rule loaded and never fired
            if (name.contains("::") || name.equals("initial-fact") || defined.test(name)) {
                continue;
            }
            Set<String> all = new LinkedHashSet<>(entry.getValue());
            all.addAll(List.of(extraSlots));
            text.append("(deftemplate ").append(name);
            for (String slot : all) {
                text.append(" (slot ").append(slot).append(")");
            }
            text.append(")\n");
        }
        return text.toString();
    }

    private void touch(String name) {
        if (name != null) {
            this.slots.computeIfAbsent(name, key -> new LinkedHashSet<>());
        }
    }

    private void add(String name, String slot) {
        if (name != null && slot != null) {
            this.slots.computeIfAbsent(name, key -> new LinkedHashSet<>()).add(slot);
        }
    }

    /**
     * Looks through anything the parser makes.
     *
     * @param facts the fact names each variable may hold a fact of: a pattern's {@code ?f <-} and
     *     the variables of a fact-set query
     */
    private void collect(Object item, Map<String, List<String>> facts) {
        if (item instanceof Rule rule) {
            Map<String, List<String>> own = new HashMap<>(facts);
            conditions(rule.getConditions(), own);
            collect(rule.getActions(), own);
            collect(rule.getModificationActions(), own);
        } else if (item instanceof Query query) {
            conditions(query.getConditions(), new HashMap<>(facts));
        } else if (item instanceof Deffacts deffacts) {
            for (ValueParam[] entry : deffacts.getFacts()) {
                fact(entry[0], entry[1], facts, false);
            }
        } else if (item instanceof DeffunctionFunction function) {
            collect(function.getFunction(), new HashMap<>(facts));
        } else if (item instanceof ShellFunction call) {
            call(call.getName(), call.getParameters(), facts);
        } else if (item instanceof FunctionParam2 call) {
            call(call.getFunctionName(), call.getParameters(), facts);
        } else if (item instanceof FunctionAction action) {
            if (action.getParameters() != null) {
                call(action.getFunctionName(), action.getParameters(), facts);
            } else {
                collect(action.getFunction(), facts);
            }
        } else if (item instanceof Object[] several) {
            for (Object one : several) {
                collect(one, facts);
            }
        } else if (item instanceof List<?> several) {
            for (Object one : several) {
                collect(one, facts);
            }
        } else if (item instanceof FactSetTemplate set) {
            for (String name : set.templates()) {
                touch(name);
            }
            facts.computeIfAbsent(set.variable(), key -> new ArrayList<>()).addAll(set.templates());
        } else if (item instanceof ValueParam value) {
            collect(value.getValue(), facts);
        } else if (item instanceof SlotParam slot) {
            collect(slot.getSlotValue(), facts);
        } else if (item instanceof Slot slot) {
            collect(slot.getValue(), facts);
        }
    }

    private void call(String name, Parameter[] params, Map<String, List<String>> facts) {
        if (params == null) {
            return;
        }
        if ("assert".equals(name) || "assert-temporal".equals(name)) {
            for (int i = 0; i + 1 < params.length; i += 2) {
                fact(params[i], params[i + 1], facts, "assert-temporal".equals(name));
            }
        } else if (("modify".equals(name) || "duplicate".equals(name))
                && params.length > 0
                && params[0] instanceof BoundParam variable) {
            slotsOf(variable, params, facts);
            collect(params, facts);
        } else if ("fact-slot-value".equals(name)
                && params.length == 2
                && params[0] instanceof BoundParam variable
                && params[1] instanceof ValueParam slot
                && slot.getValue() instanceof Symbol) {
            // ?f:slot, in a fact-set query or on a fact a pattern bound
            for (String template : facts.getOrDefault(variable.getVariableName(), List.of())) {
                add(template, slot.getValue().toString());
            }
        } else {
            collect(params, facts);
        }
    }

    /** The slots a modify or duplicate gives the fact its variable holds. */
    private void slotsOf(BoundParam variable, Parameter[] params, Map<String, List<String>> facts) {
        for (String template : facts.getOrDefault(variable.getVariableName(), List.of())) {
            for (Parameter param : params) {
                if (param instanceof SlotParam slot && slot.getSlotValue() != null) {
                    add(template, slot.getSlotValue().getName());
                }
            }
        }
    }

    /**
     * A fact as assert and deffacts hold it: its template's name and its slots.
     *
     * @param temporal the fact of an assert-temporal, where the temporal names are not slots (they
     *     were left out everywhere, so a slot named source was missing from its template)
     */
    private void fact(
            Object name, Object slotList, Map<String, List<String>> facts, boolean temporal) {
        if (!(name instanceof ValueParam template) || template.getValue() == null) {
            return;
        }
        String factName = template.getValue().toString();
        touch(factName);
        if (slotList instanceof ValueParam list && list.getValue() instanceof Object[] given) {
            for (Object each : given) {
                if (each instanceof Slot slot) {
                    if (!temporal || !TEMPORAL.contains(slot.getName())) {
                        add(factName, slot.getName());
                    }
                    collect(slot.getValue(), facts);
                }
            }
        }
    }

    private void conditions(Condition[] conditions, Map<String, List<String>> facts) {
        for (Condition condition : conditions) {
            if (condition instanceof CubeQueryCondition) {
                // a cube, not a template
                continue;
            } else if (condition instanceof ObjectCondition pattern) {
                String name = pattern.getTemplateName();
                touch(name);
                for (Constraint constraint : pattern.getConstraints()) {
                    if (constraint instanceof BoundConstraint bound && bound.getIsObjectBinding()) {
                        facts.computeIfAbsent(bound.getVariableName(), key -> new ArrayList<>())
                                .add(name);
                    } else {
                        add(name, constraint.getName());
                    }
                }
            } else if (condition instanceof TestCondition test) {
                // (test (> (fact-slot-value ?f w) 1)): the slot of a fact an earlier pattern
                // bound (a test was not looked into)
                collect(test.getFunction(), facts);
            } else if (condition instanceof NotAndCondition group) {
                conditions(group.getConditions(), facts);
            } else if (condition instanceof AndCondition group) {
                conditions(group.getConditions(), facts);
            } else if (condition instanceof OrCondition group) {
                conditions(group.getAlternatives().toArray(new Condition[0]), facts);
            } else if (condition instanceof ForallCondition forall) {
                List<Condition> all = new ArrayList<>();
                all.add(forall.getFirst());
                all.addAll(forall.getRest());
                conditions(all.toArray(new Condition[0]), facts);
            }
        }
    }
}
