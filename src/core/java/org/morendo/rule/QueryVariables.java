/*
 * Copyright 2002-2009 Jamocha
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://ruleml-dev.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.rule;

import org.morendo.rete.BoundParam;
import org.morendo.rete.FunctionParam2;
import org.morendo.rete.Parameter;
import org.morendo.rete.functions.ShellFunction;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Checks that the variables a query's conditions read are bound: by a parameter, an earlier pattern
 * or the pattern they are in, as the rule compiler demands of a rule. (One that nothing bound was
 * nil in a test, and {@code ~?z} was left out.)
 */
public final class QueryVariables {

    /** Calls that have variables of their own. */
    private static final Set<String> BINDING =
            Set.of(
                    "bind",
                    "progn$",
                    "foreach",
                    "loop-for-count",
                    "any-factp",
                    "find-fact",
                    "find-all-facts",
                    "do-for-fact",
                    "do-for-all-facts",
                    "delayed-do-for-all-facts");

    private final Predicate<String> isParameter;

    private QueryVariables(Predicate<String> isParameter) {
        this.isParameter = isParameter;
    }

    /**
     * @param isParameter whether the query declares the variable
     * @throws IllegalArgumentException for a variable that is read and not bound
     */
    public static void requireBound(Query query, Predicate<String> isParameter) {
        new QueryVariables(isParameter).visit(query.getConditions(), new HashSet<>());
    }

    private void visit(Condition[] conditions, Set<String> bound) {
        for (Condition condition : conditions) {
            if (condition instanceof NotAndCondition group) {
                visit(group.getConditions(), new HashSet<>(bound));
            } else if (condition instanceof AndCondition and) {
                visit(and.getConditions(), bound);
            } else if (condition instanceof TestCondition test) {
                if (test.getFunction() instanceof ShellFunction call
                        && call.getParameters() != null) {
                    require(List.of(call.getParameters()), bound);
                }
            } else if (condition instanceof ObjectCondition pattern) {
                Set<String> known = pattern.bindsVariables() ? bound : new HashSet<>(bound);
                visit(pattern, known);
            }
        }
    }

    private void visit(ObjectCondition pattern, Set<String> known) {
        // the variables of the pattern first: one slot may read another's
        for (Constraint constraint : pattern.getConstraints()) {
            if (constraint instanceof BoundConstraint slot && !slot.getNegated()) {
                known.add(slot.getVariableName());
            } else if (constraint instanceof PredicateConstraint predicate) {
                known.add(predicate.getVariableName());
            }
        }
        for (Constraint constraint : pattern.getConstraints()) {
            if (constraint instanceof BoundConstraint slot) {
                require(slot.getVariableName(), known);
                if (slot.hasIntraFactJoin()) {
                    for (BoundConstraint other : slot.getIntraFactJoins()) {
                        require(String.valueOf(other.getValue()), known);
                    }
                }
            } else if (constraint instanceof PredicateConstraint predicate) {
                require(predicate.getParameters(), known);
            }
        }
    }

    private void require(List<?> parameters, Set<String> bound) {
        for (Object parameter : parameters) {
            if (parameter instanceof BoundParam variable) {
                require(variable.getVariableName(), bound);
            } else if (parameter instanceof FunctionParam2 call
                    && call.getParameters() != null
                    && !BINDING.contains(call.getFunctionName())) {
                Parameter[] nested = call.getParameters();
                require(List.of(nested), bound);
            }
        }
    }

    private void require(String name, Set<String> bound) {
        if (!name.startsWith("*") && !bound.contains(name) && !this.isParameter.test(name)) {
            throw new IllegalArgumentException("variable ?" + name + " is used before it is bound");
        }
    }
}
