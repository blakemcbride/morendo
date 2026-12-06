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
package org.morendo.rule.util;

import org.morendo.rete.BaseSlot;
import org.morendo.rete.BoundParam;
import org.morendo.rete.ConversionUtils;
import org.morendo.rete.Defclass;
import org.morendo.rete.Deftemplate;
import org.morendo.rete.Evaluate;
import org.morendo.rete.Function;
import org.morendo.rete.FunctionParam2;
import org.morendo.rete.MultiSlot;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.Slot;
import org.morendo.rete.Symbol;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rete.functions.ShellFunction;
import org.morendo.rete.functions.Truth;
import org.morendo.rule.AndCondition;
import org.morendo.rule.AndLiteralConstraint;
import org.morendo.rule.BoundConstraint;
import org.morendo.rule.Condition;
import org.morendo.rule.Constraint;
import org.morendo.rule.CubeQueryCondition;
import org.morendo.rule.LiteralConstraint;
import org.morendo.rule.MultiValue;
import org.morendo.rule.MultifieldConstraint;
import org.morendo.rule.MultipleCondition;
import org.morendo.rule.ObjectCondition;
import org.morendo.rule.OrLiteralConstraint;
import org.morendo.rule.PredicateConstraint;
import org.morendo.rule.Rule;
import org.morendo.rule.TestCondition;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds facts that satisfy a rule's patterns and tests. Each field a pattern constrains is given
 * one value after the other, taken from the rule's literals and their neighbours (6 and 4 for a 5),
 * and the constraints and tests are evaluated as soon as their variables have values; a value that
 * fails one makes place for the next. Negated patterns and groups get no facts.
 */
final class FactSearch {

    /** The values tried before the search gives up. */
    private static final int LIMIT = 100_000;

    private static final BigDecimal HALF = new BigDecimal("0.5");

    /** One fact to make. */
    private static final class Pattern {
        private final int id;
        private final ObjectCondition condition;
        private final Deftemplate template;

        /** Variables of its own, those inside an exists for one. */
        private final Set<String> locals = new HashSet<>();

        private final Map<String, List<Cell>> slots = new LinkedHashMap<>();

        /** The other fact of a (multiple ...), which must not be equal. */
        private Pattern twin = null;

        Pattern(int id, ObjectCondition condition, Deftemplate template) {
            this.id = id;
            this.condition = condition;
            this.template = template;
        }

        /** The variable's name, made its own when it is local. */
        String key(String variable) {
            return this.locals.contains(variable) ? variable + "@" + this.id : variable;
        }
    }

    /** One field: a slot, or an element of a multislot's sequence, which may take several. */
    private record Cell(
            Pattern pattern, BaseSlot slot, boolean many, List<Constraint> constraints) {}

    private final Rete engine;
    private final List<Pattern> patterns = new ArrayList<>();
    private final List<Cell> cells = new ArrayList<>();
    private final List<TestCondition> tests = new ArrayList<>();

    /** The literals of the whole rule. */
    private final List<Object> literals = new ArrayList<>();

    private final Map<Cell, Object> values = new java.util.IdentityHashMap<>();
    private final Map<String, Object> variables = new HashMap<>();
    private int steps = 0;

    FactSearch(Rule rule, Rete engine) {
        this.engine = engine;
        Set<String> known = new HashSet<>();
        for (Condition condition : rule.getConditions()) {
            add(condition, known);
        }
    }

    // ----- the rule's fields -----

    private void add(Condition condition, Set<String> known) {
        if (condition instanceof AndCondition and) {
            for (Condition member : and.getConditions()) {
                add(member, known);
            }
        } else if (condition instanceof TestCondition test) {
            this.tests.add(test);
            if (test.getFunction() instanceof ShellFunction call && call.getParameters() != null) {
                collectLiterals(List.of(call.getParameters()), this.literals);
            }
        } else if (condition instanceof ObjectCondition pattern
                && !pattern.getNegated()
                && !(pattern instanceof CubeQueryCondition)
                && this.engine.findTemplate(pattern.getTemplateName())
                        instanceof Deftemplate template) {
            Pattern first = add(pattern, template, known);
            if (pattern instanceof MultipleCondition) {
                Pattern second = add(pattern, template, known);
                second.twin = first;
                // a slot the pattern leaves open tells the two apart
                for (BaseSlot slot : template.getAllSlots()) {
                    if (!second.slots.containsKey(slot.getName()) && !(slot instanceof MultiSlot)) {
                        addCell(new Cell(second, slot, false, List.of()));
                        break;
                    }
                }
            }
        }
    }

    private Pattern add(ObjectCondition condition, Deftemplate template, Set<String> known) {
        Pattern pattern = new Pattern(this.patterns.size(), condition, template);
        this.patterns.add(pattern);
        Map<String, List<Constraint>> singles = new LinkedHashMap<>();
        for (Constraint constraint : condition.getConstraints()) {
            BaseSlot slot = template.getSlot(constraint.getName());
            if (slot == null || constraint.getColumn() >= 0) {
                continue; // a fact address, or a constraint of a sequence's element
            }
            if (constraint instanceof MultifieldConstraint sequence) {
                if (slot instanceof MultiSlot && !pattern.slots.containsKey(slot.getName())) {
                    pattern.slots.put(slot.getName(), new ArrayList<>());
                    for (MultifieldConstraint.Element element : sequence.getElements()) {
                        addCell(new Cell(pattern, slot, element.multi(), element.constraints()));
                    }
                }
            } else {
                List<Constraint> together = singles.get(slot.getName());
                if (together == null) {
                    together = new ArrayList<>();
                    singles.put(slot.getName(), together);
                    addCell(new Cell(pattern, slot, slot instanceof MultiSlot, together));
                }
                together.add(constraint);
            }
        }
        for (List<Cell> slot : pattern.slots.values()) {
            for (Cell cell : slot) {
                collectLiterals(cell, this.literals);
                for (Constraint constraint : cell.constraints()) {
                    String variable = declared(constraint);
                    if (variable != null && !known.contains(variable)) {
                        if (condition.bindsVariables()) {
                            known.add(variable);
                        } else {
                            pattern.locals.add(variable);
                        }
                    }
                }
            }
        }
        return pattern;
    }

    private void addCell(Cell cell) {
        this.cells.add(cell);
        cell.pattern()
                .slots
                .computeIfAbsent(cell.slot().getName(), name -> new ArrayList<>())
                .add(cell);
    }

    /** The variable a constraint gives the field, or null. */
    private static String declared(Constraint constraint) {
        if (constraint instanceof BoundConstraint variable && !variable.getNegated()) {
            return variable.getVariableName();
        }
        return constraint instanceof PredicateConstraint predicate
                ? predicate.getVariableName()
                : null;
    }

    private static void collectLiterals(Cell cell, List<Object> out) {
        for (Constraint constraint : cell.constraints()) {
            if (constraint instanceof LiteralConstraint literal) {
                out.add(orNil(literal.getValue()));
            } else if (constraint instanceof PredicateConstraint predicate) {
                collectLiterals(predicate.getParameters(), out);
            } else {
                for (MultiValue value : multiValues(constraint)) {
                    out.add(orNil(value.getValue()));
                }
            }
        }
    }

    private static void collectLiterals(Collection<?> parameters, List<Object> out) {
        for (Object parameter : parameters) {
            if (parameter instanceof ValueParam value) {
                out.add(orNil(value.getValue()));
            } else if (parameter instanceof FunctionParam2 call && call.getParameters() != null) {
                collectLiterals(List.of(call.getParameters()), out);
            }
        }
    }

    /** The values of an {@code a|b} or {@code ~a&~b}; none for another constraint. */
    private static List<MultiValue> multiValues(Constraint constraint) {
        List<MultiValue> values = new ArrayList<>();
        if (constraint instanceof OrLiteralConstraint
                || constraint instanceof AndLiteralConstraint) {
            for (Object value : (List<?>) constraint.getValue()) {
                values.add((MultiValue) value);
            }
        }
        return values;
    }

    private static Object orNil(Object value) {
        return value == null ? Symbol.NIL : value;
    }

    // ----- the search -----

    /** The facts and Java objects, or null when no values were found. */
    List<Object> find() {
        if (!search(0)) {
            return null;
        }
        List<Object> facts = new ArrayList<>();
        Set<String> made = new HashSet<>();
        for (Pattern pattern : this.patterns) {
            if (pattern.template.getClassName() != null) {
                facts.add(object(pattern));
            } else if (made.add(text(pattern))) {
                // an equal fact would not be asserted again
                facts.add(fact(pattern));
            }
        }
        return facts;
    }

    private boolean search(int index) {
        if (index == this.cells.size()) {
            for (Pattern pattern : this.patterns) {
                if (pattern.twin != null && text(pattern).equals(text(pattern.twin))) {
                    return false;
                }
            }
            return true;
        }
        Cell cell = this.cells.get(index);
        for (Object value : candidates(cell)) {
            if (++this.steps > LIMIT) {
                return false;
            }
            this.values.put(cell, value);
            Set<String> added = new HashSet<>();
            for (Constraint constraint : cell.constraints()) {
                String variable = declared(constraint);
                if (variable != null
                        && this.variables.putIfAbsent(cell.pattern().key(variable), value)
                                == null) {
                    added.add(cell.pattern().key(variable));
                }
            }
            if (consistent(index, added) && search(index + 1)) {
                return true;
            }
            this.variables.keySet().removeAll(added);
            this.values.remove(cell);
        }
        return false;
    }

    /** Whether what can be evaluated since the last value was given holds. */
    private boolean consistent(int index, Set<String> added) {
        for (int i = 0; i <= index; i++) {
            Cell cell = this.cells.get(i);
            for (Constraint constraint : cell.constraints()) {
                Set<String> reads = reads(constraint, cell.pattern());
                if ((i == index || !Collections.disjoint(reads, added))
                        && this.variables.keySet().containsAll(reads)
                        && !holds(constraint, cell)) {
                    return false;
                }
            }
        }
        for (TestCondition test : this.tests) {
            if (test.getFunction() instanceof ShellFunction call && call.getParameters() != null) {
                Set<String> reads = new HashSet<>();
                collectVariables(List.of(call.getParameters()), null, reads);
                if (!Collections.disjoint(reads, added)
                        && this.variables.keySet().containsAll(reads)
                        && isTrue(call.getName(), List.of(call.getParameters()), null)
                                == test.isNegated()) {
                    return false;
                }
            }
        }
        return true;
    }

    private static Set<String> reads(Constraint constraint, Pattern pattern) {
        Set<String> names = new HashSet<>();
        if (constraint instanceof BoundConstraint variable) {
            names.add(pattern.key(variable.getVariableName()));
            if (variable.hasIntraFactJoin()) {
                for (BoundConstraint other : variable.getIntraFactJoins()) {
                    names.add(pattern.key(String.valueOf(other.getValue())));
                }
            }
        } else if (constraint instanceof PredicateConstraint predicate) {
            names.add(pattern.key(predicate.getVariableName()));
            collectVariables(predicate.getParameters(), pattern, names);
        }
        return names;
    }

    private static void collectVariables(
            Collection<?> parameters, Pattern pattern, Set<String> out) {
        for (Object parameter : parameters) {
            if (parameter instanceof BoundParam variable) {
                if (!isGlobal(variable)) {
                    out.add(key(variable, pattern));
                }
            } else if (parameter instanceof FunctionParam2 call && call.getParameters() != null) {
                collectVariables(List.of(call.getParameters()), pattern, out);
            }
        }
    }

    private static boolean isGlobal(BoundParam variable) {
        return variable.getVariableName().startsWith("*");
    }

    private static String key(BoundParam variable, Pattern pattern) {
        return pattern == null
                ? variable.getVariableName()
                : pattern.key(variable.getVariableName());
    }

    private boolean holds(Constraint constraint, Cell cell) {
        Object value = this.values.get(cell);
        Pattern pattern = cell.pattern();
        if (constraint instanceof LiteralConstraint literal) {
            return equal(value, literal.getValue()) != literal.getNegated();
        } else if (constraint instanceof AndLiteralConstraint) {
            return multiValues(constraint).stream()
                    .allMatch(v -> equal(value, v.getValue()) != v.getNegated());
        } else if (constraint instanceof OrLiteralConstraint) {
            return multiValues(constraint).stream()
                    .anyMatch(v -> equal(value, v.getValue()) != v.getNegated());
        } else if (constraint instanceof BoundConstraint variable) {
            Object bound = this.variables.get(pattern.key(variable.getVariableName()));
            if (equal(value, bound) == variable.getNegated()) {
                return false;
            }
            if (variable.hasIntraFactJoin()) {
                for (BoundConstraint other : variable.getIntraFactJoins()) {
                    Object read = this.variables.get(pattern.key(String.valueOf(other.getValue())));
                    if (equal(value, read) == other.getNegated()) {
                        return false;
                    }
                }
            }
            return true;
        } else if (constraint instanceof PredicateConstraint predicate) {
            return equal(value, this.variables.get(pattern.key(predicate.getVariableName())))
                    && isTrue(predicate.getFunctionName(), predicate.getParameters(), pattern);
        }
        return true;
    }

    private static boolean equal(Object left, Object right) {
        return Evaluate.evaluateEqual(orNil(left), orNil(right));
    }

    // ----- calls, with the variables' values in their place -----

    private boolean isTrue(String function, List<?> parameters, Pattern pattern) {
        try {
            return Truth.isTrue(call(function, parameters, pattern));
        } catch (RuntimeException e) {
            return false; // (> ?x 5) with a string
        }
    }

    private Object call(String name, List<?> parameters, Pattern pattern) {
        Function function = this.engine.findFunction(name);
        if (function == null) {
            throw new IllegalArgumentException("unknown function: " + name);
        }
        ReturnVector answer = function.executeFunction(this.engine, resolve(parameters, pattern));
        return answer == null || answer.size() == 0 ? null : answer.firstReturnValue().getValue();
    }

    private Parameter[] resolve(List<?> parameters, Pattern pattern) {
        Parameter[] resolved = new Parameter[parameters.size()];
        for (int i = 0; i < resolved.length; i++) {
            Parameter parameter = (Parameter) parameters.get(i);
            if (parameter instanceof BoundParam variable && !isGlobal(variable)) {
                resolved[i] =
                        new ValueParam(
                                ValueType.OBJECT, this.variables.get(key(variable, pattern)));
            } else if (parameter instanceof FunctionParam2 call && call.getParameters() != null) {
                FunctionParam2 copy = new FunctionParam2();
                copy.setFunctionName(call.getFunctionName());
                copy.setEngine(this.engine);
                copy.setParameters(resolve(List.of(call.getParameters()), pattern));
                resolved[i] = copy;
            } else {
                resolved[i] = parameter;
            }
        }
        return resolved;
    }

    // ----- the values to try -----

    private Collection<Object> candidates(Cell cell) {
        for (Constraint constraint : cell.constraints()) {
            String variable = declared(constraint);
            if (variable != null && this.variables.containsKey(cell.pattern().key(variable))) {
                return List.of(this.variables.get(cell.pattern().key(variable)));
            }
        }
        for (Constraint constraint : cell.constraints()) {
            if (constraint instanceof LiteralConstraint literal && !literal.getNegated()) {
                return List.of(orNil(literal.getValue()));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        if (cell.many()) {
            BigDecimal one = BigDecimal.ONE;
            for (Object[] list :
                    new Object[][] {
                        {}, {one}, {one, BigDecimal.TWO}, {one, BigDecimal.TWO, new BigDecimal(3)}
                    }) {
                out.put(ConversionUtils.formatList(list), list);
            }
            for (Object literal : this.literals) {
                Object[] list = {literal};
                out.put(ConversionUtils.formatList(list), list);
            }
            out.put("all", this.literals.toArray());
            return out.values();
        }
        for (Constraint constraint : cell.constraints()) {
            for (MultiValue value : multiValues(constraint)) {
                if (!value.getNegated()) {
                    offer(orNil(value.getValue()), null, out);
                }
            }
            if (constraint instanceof PredicateConstraint predicate) {
                offerEqual(predicate, cell, out);
            }
        }
        ValueType type = cell.slot().getValueType();
        List<Object> own = new ArrayList<>();
        collectLiterals(cell, own);
        own.forEach(literal -> offerNear(literal, type, out));
        offer(BigDecimal.ONE, type, out);
        new ArrayList<>(this.variables.values()).forEach(value -> offerNear(value, type, out));
        this.literals.forEach(literal -> offerNear(literal, type, out));
        for (Object value :
                new Object[] {
                    BigDecimal.TWO,
                    BigDecimal.ZERO,
                    new BigDecimal(-1),
                    BigDecimal.TEN,
                    new BigDecimal(100),
                    new BigDecimal(1000),
                    "a",
                    "b",
                    Symbol.of("a"),
                    Symbol.of("b"),
                    Boolean.TRUE,
                    Boolean.FALSE
                }) {
            offer(value, type, out);
        }
        if (type == ValueType.DATE) {
            offer(Instant.now(), null, out);
        }
        offer(Symbol.NIL, null, out);
        return out.values();
    }

    /** For {@code =(+ ?x 1)}, which is (eq ?own (+ ?x 1)), and the like: what it is equal to. */
    private void offerEqual(PredicateConstraint predicate, Cell cell, Map<String, Object> out) {
        if (!Set.of("eq", "=").contains(predicate.getFunctionName())) {
            return;
        }
        for (Object parameter : predicate.getParameters()) {
            Set<String> reads = new HashSet<>();
            collectVariables(List.of(parameter), cell.pattern(), reads);
            if (this.variables.keySet().containsAll(reads)) {
                try {
                    Parameter resolved = resolve(List.of(parameter), cell.pattern())[0];
                    offer(orNil(resolved.getValue(this.engine, ValueType.OBJECT)), null, out);
                } catch (RuntimeException e) {
                    // no value with these variables
                }
            }
        }
    }

    /** The value's neighbours, then itself. */
    private static void offerNear(Object value, ValueType type, Map<String, Object> out) {
        if (value instanceof Number number) {
            BigDecimal exact;
            try {
                exact = new BigDecimal(number.toString());
            } catch (NumberFormatException e) {
                return; // not a number or infinite
            }
            offer(exact.add(BigDecimal.ONE), type, out);
            offer(exact.subtract(BigDecimal.ONE), type, out);
            offer(exact, type, out);
            offer(exact.add(HALF), type, out);
        } else if (value instanceof Symbol symbol) {
            offer(Symbol.of("not-" + symbol), type, out);
            offer(symbol, type, out);
        } else if (value instanceof String text) {
            offer("not " + text, type, out);
            offer(text, type, out);
        } else if (value instanceof Boolean truth) {
            offer(!truth, type, out);
            offer(truth, type, out);
        }
    }

    /** Adds a value that fits the slot's type (any when null). */
    private static void offer(Object value, ValueType type, Map<String, Object> out) {
        if (type == null || fits(value, type)) {
            out.putIfAbsent(ConversionUtils.formatSlot(value), value);
        }
    }

    private static boolean fits(Object value, ValueType type) {
        return switch (type) {
            case INT_PRIM,
                    INTEGER_OBJECT,
                    SHORT_PRIM,
                    SHORT_OBJECT,
                    LONG_PRIM,
                    LONG_OBJECT,
                    BYTE_PRIM,
                    BYTE_OBJECT,
                    BIG_INTEGER ->
                    value instanceof BigDecimal number && number.stripTrailingZeros().scale() <= 0;
            case FLOAT_PRIM,
                    FLOAT_OBJECT,
                    DOUBLE_PRIM,
                    DOUBLE_OBJECT,
                    BIG_DECIMAL,
                    NUMERIC_INCLUSIVE ->
                    value instanceof Number;
            case BOOLEAN_PRIM, BOOLEAN_OBJECT -> value instanceof Boolean;
            case STRING -> value instanceof String;
            case SYMBOL -> value instanceof Symbol;
            case DATE -> value instanceof Instant;
            default -> true;
        };
    }

    // ----- the facts -----

    private Map<String, Object> slotValues(Pattern pattern) {
        Map<String, Object> slots = new LinkedHashMap<>();
        for (Map.Entry<String, List<Cell>> slot : pattern.slots.entrySet()) {
            if (pattern.template.getSlot(slot.getKey()) instanceof MultiSlot) {
                List<Object> fields = new ArrayList<>();
                for (Cell cell : slot.getValue()) {
                    Object value = this.values.get(cell);
                    if (value instanceof Object[] several) {
                        fields.addAll(List.of(several));
                    } else {
                        fields.add(value);
                    }
                }
                slots.put(slot.getKey(), fields.toArray());
            } else {
                Object value = this.values.get(slot.getValue().get(0));
                slots.put(
                        slot.getKey(),
                        ConversionUtils.convert(
                                pattern.template.getSlot(slot.getKey()).getValueType(), value));
            }
        }
        return slots;
    }

    private String text(Pattern pattern) {
        StringBuilder text = new StringBuilder(pattern.template.getName());
        new java.util.TreeMap<>(slotValues(pattern))
                .forEach(
                        (slot, value) ->
                                text.append(' ')
                                        .append(slot)
                                        .append(' ')
                                        .append(ConversionUtils.formatSlot(value)));
        return text.toString();
    }

    private Object fact(Pattern pattern) {
        List<Slot> slots = new ArrayList<>();
        slotValues(pattern).forEach((name, value) -> slots.add(new Slot(name, value)));
        return pattern.template.createFact(slots.toArray(), -1);
    }

    private Object object(Pattern pattern) {
        Defclass type = this.engine.findDeclassByTemplate(pattern.template.getName());
        try {
            Object object = type.getClassObject().getDeclaredConstructor().newInstance();
            slotValues(pattern)
                    .forEach(
                            (name, value) ->
                                    type.setFieldValue(
                                            pattern.template.getSlot(name).getId(), object, value));
            return object;
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException(
                    "cannot create a " + pattern.template.getClassName() + ": " + e, e);
        }
    }
}
