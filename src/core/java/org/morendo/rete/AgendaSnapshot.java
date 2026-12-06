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

import org.morendo.rule.Rule;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An engine's agenda at one moment: the matches waiting to fire, what decides their order, and the
 * focus stack. {@link #restore} puts it back once the engine holds the same facts again, be they
 * the same objects or the same data asserted anew, so that the engine fires what it would have
 * fired then, in the same order. This is how a pooled engine answers every request as a fresh one
 * does.
 */
public final class AgendaSnapshot {

    /**
     * A fact of a match: the n-th of its template, and the fields a multifield pattern gave its
     * variables.
     */
    private record Ref(Template template, int ordinal, List<Object> fields) {}

    private record Match(Rule rule, List<Ref> facts) {}

    /** An activation; the match is null for modification actions, whose facts are gone. */
    private record Pending(Match match, Rule rule, Index index, long change, long sequence) {}

    private record Known(Fact fact, long recency) {}

    private final Rete engine;
    private final Map<Template, List<Known>> facts;
    private final List<Pending> pending = new ArrayList<>();
    private final List<Module> focus;

    public AgendaSnapshot(Rete engine) {
        this.engine = engine;
        this.facts = facts(engine);
        this.focus = engine.getWorkingMemory().getFocusStack();
        Map<Fact, Integer> ordinals = ordinals(this.facts);
        for (Module module : engine.getWorkingMemory().getModules()) {
            for (Activation activation : module.listActivations()) {
                if (activation instanceof LinkedActivation act) {
                    this.pending.add(
                            new Pending(
                                    act instanceof ModificationActivation
                                            ? null
                                            : match(act.getRule(), act.getIndex(), ordinals),
                                    act.getRule(),
                                    act.getIndex(),
                                    act.getChange(),
                                    act.getSequence()));
                }
            }
        }
    }

    /** The facts by template, in the order of their ids; the cubes' own facts are left out. */
    private static Map<Template, List<Known>> facts(Rete engine) {
        List<Fact> sorted = new ArrayList<>(engine.getAllFacts());
        sorted.sort(Comparator.comparingLong(Fact::getFactId));
        Map<Template, List<Known>> facts = new LinkedHashMap<>();
        for (Fact fact : sorted) {
            if (!(fact.getObjectInstance() instanceof Cube)) {
                facts.computeIfAbsent(fact.getDeftemplate(), t -> new ArrayList<>())
                        .add(new Known(fact, fact.getRecency()));
            }
        }
        return facts;
    }

    private static Map<Fact, Integer> ordinals(Map<Template, List<Known>> facts) {
        Map<Fact, Integer> ordinals = new java.util.IdentityHashMap<>();
        for (List<Known> known : facts.values()) {
            for (int idx = 0; idx < known.size(); idx++) {
                ordinals.put(known.get(idx).fact(), idx);
            }
        }
        return ordinals;
    }

    private static Match match(Rule rule, Index index, Map<Fact, Integer> ordinals) {
        List<Ref> refs = new ArrayList<>();
        for (Fact fact : index.getFacts()) {
            refs.add(
                    new Ref(
                            fact.getDeftemplate(),
                            // a cube's result is in no working memory
                            ordinals.getOrDefault(fact.base(), -1),
                            fact instanceof MultifieldFact split ? comparable(split) : List.of()));
        }
        return new Match(rule, refs);
    }

    /** The fields of a segmentation, its lists as lists, which compare by their elements. */
    private static List<Object> comparable(MultifieldFact split) {
        return Arrays.stream(split.getFields())
                .map(field -> field instanceof Object[] list ? Arrays.asList(list) : field)
                .toList();
    }

    /** Whether the engine holds the facts it held: as many of each template, with equal values. */
    private boolean sameFacts(Map<Template, List<Known>> now) {
        if (!now.keySet().equals(this.facts.keySet())) {
            return false;
        }
        for (Map.Entry<Template, List<Known>> entry : this.facts.entrySet()) {
            List<Known> before = entry.getValue();
            List<Known> after = now.get(entry.getKey());
            if (before.size() != after.size()) {
                return false;
            }
            for (int idx = 0; idx < before.size(); idx++) {
                Fact a = before.get(idx).fact();
                Fact b = after.get(idx).fact();
                boolean object = a.getObjectInstance() != null;
                // an object's fact has the values of a new copy of the same object
                if (a != b
                        && (object != (b.getObjectInstance() != null)
                                || (!object && !a.equalityIndex().equals(b.equalityIndex())))) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Puts the agenda and the focus back: the matches that waited wait again, in their old order,
     * and every other match counts as fired. Answers false, and changes nothing, when the engine's
     * facts are not those of the snapshot.
     */
    public boolean restore() {
        Map<Template, List<Known>> now = facts(this.engine);
        if (!sameFacts(now)) {
            return false;
        }
        now.forEach(
                (template, known) -> {
                    for (int idx = 0; idx < known.size(); idx++) {
                        known.get(idx)
                                .fact()
                                .setRecency(this.facts.get(template).get(idx).recency());
                    }
                });
        WorkingMemory memory = this.engine.getWorkingMemory();
        Collection<Module> modules = memory.getModules();
        for (Module module : modules) {
            for (Activation act : module.listActivations()) {
                module.removeActivation(act);
                if (act instanceof LinkedActivation match) {
                    match.setFired(true);
                }
            }
        }
        Map<Rule, Map<Match, Deque<Index>>> matches = new HashMap<>();
        Map<Fact, Integer> ordinals = ordinals(now);
        for (Pending waiting : this.pending) {
            Rule rule = waiting.rule();
            LinkedActivation act = null;
            if (waiting.match() == null) {
                act = new ModificationActivation(rule, waiting.index());
            } else if (rule.getTerminalNode() instanceof TerminalNode2 node) {
                Map<Index, Activation> fired = memory.getTerminalMemory(node);
                Deque<Index> same =
                        matches.computeIfAbsent(rule, r -> byMatch(r, fired, ordinals))
                                .get(waiting.match());
                if (same != null && !same.isEmpty()) {
                    Index index = same.poll();
                    act = new LinkedActivation(rule, index);
                    act.setTerminalNode(node);
                    fired.put(index, act);
                }
            }
            if (act != null) {
                act.stamp(waiting.change(), waiting.sequence());
                rule.getModule().addActivation(act);
            }
        }
        memory.resetFocus();
        memory.setCurrentModule(this.focus.get(this.focus.size() - 1));
        for (int idx = this.focus.size() - 2; idx >= 0; idx--) {
            memory.pushFocus(this.focus.get(idx));
        }
        return true;
    }

    private static Map<Match, Deque<Index>> byMatch(
            Rule rule, Map<Index, Activation> memory, Map<Fact, Integer> ordinals) {
        Map<Match, Deque<Index>> matches = new HashMap<>();
        for (Index index : memory.keySet()) {
            matches.computeIfAbsent(match(rule, index, ordinals), m -> new ArrayDeque<>())
                    .add(index);
        }
        return matches;
    }
}
