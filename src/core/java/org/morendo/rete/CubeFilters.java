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

import org.morendo.rule.AndLiteralConstraint;
import org.morendo.rule.Constraint;
import org.morendo.rule.CubeQueryCondition;
import org.morendo.rule.LiteralConstraint;
import org.morendo.rule.MultiValue;
import org.morendo.rule.OrLiteralConstraint;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;

/**
 * The filters of a cubequery that no index answers: literals, {@code (Region "east")}, {@code
 * (Region ~"east")}, {@code (Region "east"|"west")}, and predicates that are not a plain
 * comparison, {@code (Region ?r&"east"|"west")}. On a dimension they select the rows, on a measure
 * they accept or refuse the result. (The literals were ignored, so the measures were those of the
 * whole cube, and such a predicate never matched.)
 */
public final class CubeFilters {

    private record Literal(Object value, boolean negated) {}

    /** One slot's literals, all of which or any of which the value must satisfy. */
    private record Filter(int column, List<Literal> values, boolean any) {

        boolean accepts(Object value) {
            for (Literal literal : this.values) {
                boolean holds = Evaluate.evaluateEqual(value, literal.value()) != literal.negated();
                if (holds == this.any) {
                    return this.any;
                }
            }
            return !this.any;
        }
    }

    /** A slot compared with a parameter of the query, whose value each run gives. */
    private record Parameter(int column, String name, boolean negated, boolean dimension) {

        boolean accepts(Object value, Rete engine) {
            return Evaluate.evaluateEqual(value, engine.getBinding(this.name)) != this.negated;
        }
    }

    private final List<Parameter> parameters = new ArrayList<>();
    private final List<Filter> dimensions = new ArrayList<>();
    private final List<Filter> measures = new ArrayList<>();
    private final List<Binding2> dimensionCalls = new ArrayList<>();
    private final List<Binding2> measureCalls = new ArrayList<>();
    private final List<Binding> tuple = new ArrayList<>();

    public CubeFilters(CubeQueryCondition condition, Cube cube, Rete engine) {
        for (Constraint constraint : condition.getConstraints()) {
            List<Literal> values = literalsOf(constraint);
            if (values == null) {
                continue;
            }
            boolean any = constraint instanceof OrLiteralConstraint;
            CubeDimension dimension = cube.getDimension(constraint.getName());
            CubeBinding binding =
                    dimension != null
                            ? (CubeBinding) dimension.getBinding()
                            : cube.getBindingBySlot(constraint.getName());
            if (dimension != null) {
                // the literal as the source slot's type reads it
                BaseSlot source =
                        engine.findTemplate(binding.getTemplateName())
                                .getSlot(binding.getSlotName());
                values =
                        values.stream()
                                .map(
                                        v ->
                                                new Literal(
                                                        ConversionUtils.convert(
                                                                source.getValueType(), v.value()),
                                                        v.negated()))
                                .toList();
            }
            (dimension != null ? this.dimensions : this.measures)
                    .add(new Filter(binding.getRightIndex(), values, any));
        }
    }

    /** The literals of a constraint; null when it is of another kind. */
    private static List<Literal> literalsOf(Constraint constraint) {
        if (constraint instanceof LiteralConstraint literal) {
            return List.of(new Literal(literal.getValue(), literal.getNegated()));
        } else if (constraint instanceof AndLiteralConstraint and) {
            return literals(and.getValue());
        } else if (constraint instanceof OrLiteralConstraint or) {
            return literals(or.getValue());
        }
        return null;
    }

    private static List<Literal> literals(Object values) {
        return ((List<?>) values)
                .stream()
                        .map(MultiValue.class::cast)
                        .map(mv -> new Literal(mv.getValue(), mv.getNegated()))
                        .toList();
    }

    /** Whether the constraint is one of these filters. */
    public static boolean isLiteral(Constraint constraint) {
        return literalsOf(constraint) != null;
    }

    /** Adds a query parameter a dimension or a measure is compared with. */
    public void addParameter(int column, String name, boolean negated, boolean dimension) {
        this.parameters.add(new Parameter(column, name, negated, dimension));
    }

    /** Adds a predicate on a dimension or a measure and the tuple's values it reads. */
    public void addCall(Binding2 call, boolean dimension, List<Binding> tupleValues) {
        (dimension ? this.dimensionCalls : this.measureCalls).add(call);
        for (Binding value : tupleValues) {
            Binding2 key = new Binding2(Operator.EQUAL);
            key.setLeftRow(value.getLeftRow());
            key.setLeftIndex(value.getLeftIndex());
            this.tuple.add(key);
        }
    }

    /**
     * The bindings whose values decide the answer: the comparisons' and those the predicates read.
     * Tuples equal in them share one result.
     */
    public Binding[] keys(Binding[] comparisons) {
        List<Binding> keys = new ArrayList<>(List.of(comparisons));
        keys.addAll(this.tuple);
        return keys.toArray(new Binding[0]);
    }

    /** Removes the rows a dimension's filter refuses. */
    public void select(
            Collection<Object> rows, Cube cube, Fact[] left, ResultsetFact result, Rete engine) {
        for (Filter filter : this.dimensions) {
            Binding source = cube.getDimensions()[filter.column()].getBinding();
            rows.removeIf(row -> !filter.accepts(valueOf(row, source)));
        }
        for (Parameter parameter : this.parameters) {
            if (parameter.dimension()) {
                Binding source = cube.getDimensions()[parameter.column()].getBinding();
                rows.removeIf(row -> !parameter.accepts(valueOf(row, source), engine));
            }
        }
        for (Binding2 call : this.dimensionCalls) {
            int column = call.getRightIndex();
            Binding source = cube.getDimensions()[column].getBinding();
            rows.removeIf(
                    row -> {
                        result.setSlotValue(column, valueOf(row, source));
                        return !call.matches(left, result, engine, false);
                    });
        }
        // (Region ?r&"east"): ?r reads the one value the rows have, and nil when they have several
        Stream.concat(
                        Stream.concat(
                                this.dimensions.stream().map(Filter::column),
                                this.parameters.stream()
                                        .filter(Parameter::dimension)
                                        .map(Parameter::column)),
                        this.dimensionCalls.stream().map(Binding2::getRightIndex))
                .distinct()
                .forEach(
                        column -> {
                            Binding source = cube.getDimensions()[column].getBinding();
                            List<Object> values =
                                    rows.stream()
                                            .map(row -> valueOf(row, source))
                                            .distinct()
                                            .limit(2)
                                            .toList();
                            result.setSlotValue(
                                    column, values.size() == 1 ? values.get(0) : Symbol.NIL);
                        });
    }

    private static Object valueOf(Object row, Binding source) {
        return ((Index) row).getFacts()[source.getLeftRow()].getSlotValue(source.getLeftIndex());
    }

    /** Whether the calculated measures pass their filters. */
    public boolean accepts(Fact[] left, ResultsetFact result, Rete engine) {
        return this.measures.stream()
                        .allMatch(filter -> filter.accepts(result.getSlotValue(filter.column())))
                && this.parameters.stream()
                        .filter(p -> !p.dimension())
                        .allMatch(p -> p.accepts(result.getSlotValue(p.column()), engine))
                && this.measureCalls.stream()
                        .allMatch(call -> call.matches(left, result, engine, false));
    }
}
