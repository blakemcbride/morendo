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
package org.morendo.rete.functions;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Fact;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.Template;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rete.functions.control.ControlFlow;
import org.morendo.rete.functions.control.LocalVariables;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The CLIPS fact-set queries: {@code any-factp}, {@code find-fact}, {@code find-all-facts}, {@code
 * do-for-fact}, {@code do-for-all-facts} and {@code delayed-do-for-all-facts}. The first argument
 * is the template list the parser builds ({@link FactSetTemplate}s), the second the query, the rest
 * the actions. Every combination of facts is tried, the last variable varying fastest, a variable's
 * facts template by template and in id order within one; the variables hold the facts while the
 * query and the actions run.
 */
public final class FactSetFunction implements Function {

    /** What the function does with the combinations that satisfy the query. */
    public enum Kind {
        ANY("any-factp"),
        FIND_FIRST("find-fact"),
        FIND_ALL("find-all-facts"),
        DO_FIRST("do-for-fact"),
        DO_ALL("do-for-all-facts"),
        DELAYED_DO_ALL("delayed-do-for-all-facts");

        private final String functionName;

        Kind(String functionName) {
            this.functionName = functionName;
        }

        public String functionName() {
            return this.functionName;
        }
    }

    private final Kind kind;

    public FactSetFunction(Kind kind) {
        this.kind = kind;
    }

    public String getName() {
        return this.kind.functionName();
    }

    public ValueType getReturnType() {
        return switch (this.kind) {
            case ANY -> ValueType.BOOLEAN_OBJECT;
            case FIND_FIRST, FIND_ALL -> ValueType.ARRAY;
            default -> ValueType.OBJECT;
        };
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        List<FactSetTemplate> specs = templates(params);
        if (params.length < 2) {
            throw new IllegalArgumentException(getName() + ": a template list and a query");
        }
        boolean doing =
                this.kind == Kind.DO_FIRST
                        || this.kind == Kind.DO_ALL
                        || this.kind == Kind.DELAYED_DO_ALL;
        if (!doing && params.length > 2) {
            throw new IllegalArgumentException(getName() + " takes no actions after its query");
        }
        List<List<Fact>> candidates = new ArrayList<>();
        for (FactSetTemplate spec : specs) {
            candidates.add(candidates(engine, spec));
        }
        // the query's variables are its own: a name has its earlier value again afterwards
        LocalVariables locals =
                new LocalVariables(
                        engine,
                        specs.stream().map(FactSetTemplate::variable).toArray(String[]::new));
        Search search = new Search(engine, specs, candidates, params);
        try {
            search.run(0, new Fact[specs.size()]);
        } catch (ControlFlow flow) {
            if (flow.isReturn()) {
                throw flow;
            }
            // (break) ends the query
        } finally {
            locals.restore();
        }
        Object value =
                switch (this.kind) {
                    case ANY -> search.matched;
                    case FIND_FIRST, FIND_ALL -> search.found.toArray();
                    default -> search.matched ? search.last : Boolean.FALSE;
                };
        DefaultReturnVector ret = new DefaultReturnVector();
        if (value != null) {
            // an action that gives no value (printout) leaves the query none
            ret.addReturnValue(new DefaultReturnValue(getReturnType(), value));
        }
        return ret;
    }

    @SuppressWarnings("unchecked")
    private List<FactSetTemplate> templates(Parameter[] params) {
        if (params == null
                || params.length == 0
                || !(params[0] instanceof ValueParam vp)
                || !(vp.getValue() instanceof List<?> list)
                || list.isEmpty()
                || !(list.get(0) instanceof FactSetTemplate)) {
            throw new IllegalArgumentException(
                    getName() + ": the first argument is a template list, ((?f template))");
        }
        return (List<FactSetTemplate>) list;
    }

    /**
     * The facts of the spec's templates now: template by template in the order written, as in
     * CLIPS, and in id order within a template (they were in id order over all of them).
     */
    private List<Fact> candidates(Rete engine, FactSetTemplate spec) {
        List<String> names = new ArrayList<>();
        for (String name : spec.templates()) {
            Template template = engine.findTemplate(name);
            if (template == null) {
                throw new IllegalArgumentException(getName() + ": no template named " + name);
            }
            if (!names.contains(template.getName())) {
                names.add(template.getName());
            }
        }
        List<Fact> facts = new ArrayList<>();
        for (Fact fact : engine.getAllFacts()) {
            if (names.contains(fact.getDeftemplate().getName())) {
                facts.add(fact);
            }
        }
        facts.sort(
                Comparator.comparingInt(
                                (Fact fact) -> names.indexOf(fact.getDeftemplate().getName()))
                        .thenComparingLong(Fact::getFactId));
        return facts;
    }

    /** The walk over the combinations, and what it found. */
    private final class Search {
        final Rete engine;
        final List<FactSetTemplate> specs;
        final List<List<Fact>> candidates;
        final Parameter[] params;
        final List<Fact[]> delayed = new ArrayList<>();
        final List<Fact> found = new ArrayList<>();
        boolean matched;
        Object last = Boolean.FALSE;

        Search(Rete engine, List<FactSetTemplate> specs, List<List<Fact>> c, Parameter[] p) {
            this.engine = engine;
            this.specs = specs;
            this.candidates = c;
            this.params = p;
        }

        void run(int depth, Fact[] tuple) {
            walk(depth, tuple);
            // delayed-do-for-all-facts: the actions run once every combination is known
            for (Fact[] facts : this.delayed) {
                // a set with a fact an earlier action retracted is skipped, as in CLIPS
                Fact[] now = current(facts);
                if (now != null) {
                    bind(now);
                    act();
                }
            }
        }

        /** True once the search is over (a function that stops at the first match). */
        private boolean walk(int depth, Fact[] tuple) {
            if (depth == tuple.length) {
                // the actions of an earlier combination may have retracted one of these facts
                // (the facts go into an array of their own: writing a null into the walk's
                // array failed at the next combination)
                tuple = current(tuple);
                if (tuple == null) {
                    return false;
                }
                bind(tuple);
                if (!Truth.isTrue(Truth.value(this.engine, this.params[1]))) {
                    return false;
                }
                this.matched = true;
                switch (FactSetFunction.this.kind) {
                    case ANY:
                        return true;
                    case FIND_FIRST:
                        this.found.addAll(List.of(tuple));
                        return true;
                    case FIND_ALL:
                        this.found.addAll(List.of(tuple));
                        return false;
                    case DO_FIRST:
                        act();
                        return true;
                    case DO_ALL:
                        act();
                        return false;
                    default:
                        this.delayed.add(tuple.clone());
                        return false;
                }
            }
            for (Fact candidate : this.candidates.get(depth)) {
                // a fact the actions retracted is skipped, one they modified is seen as it is now
                Fact fact = this.engine.currentFact(candidate);
                if (fact == null) {
                    continue;
                }
                tuple[depth] = fact;
                if (walk(depth + 1, tuple)) {
                    return true;
                }
            }
            return false;
        }

        /** The facts as they are now, or null when one of them was retracted. */
        private Fact[] current(Fact[] tuple) {
            Fact[] now = new Fact[tuple.length];
            for (int idx = 0; idx < tuple.length; idx++) {
                now[idx] = this.engine.currentFact(tuple[idx]);
                if (now[idx] == null) {
                    return null;
                }
            }
            return now;
        }

        private void bind(Fact[] tuple) {
            for (int idx = 0; idx < tuple.length; idx++) {
                this.engine.setBindingValue(this.specs.get(idx).variable(), tuple[idx]);
            }
        }

        private void act() {
            for (int idx = 2; idx < this.params.length; idx++) {
                this.last = Truth.value(this.engine, this.params[idx]);
            }
        }
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam[].class};
    }

    public String toPPString(Parameter[] params, int indents) {
        String usage =
                switch (this.kind) {
                    case ANY, FIND_FIRST, FIND_ALL -> " <query>)";
                    default -> " <query> <action>*)";
                };
        return "(" + getName() + " ((?var <template>+)+)" + usage;
    }
}
