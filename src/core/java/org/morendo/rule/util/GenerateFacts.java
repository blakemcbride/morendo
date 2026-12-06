/*
 * Copyright 2002-2006 Peter Lin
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
package org.morendo.rule.util;

import org.morendo.rete.Rete;
import org.morendo.rule.Rule;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Peter Lin
 *     <p>The class will generate the trigger facts for a single rule. The purpose of this is to
 *     make it easier to test a rule. Since a rule knows what conditions it needs, it makes sense to
 *     generate the trigger facts instead of doing it manually.
 */
public class GenerateFacts {
    public GenerateFacts() {
        super();
    }

    /**
     * Facts, and Java objects for the patterns on classes, that satisfy the rule's patterns and
     * tests together; a negated pattern gets none. Empty when the rule has no pattern to satisfy or
     * no values were found.
     */
    public static ArrayList<Object> generateFacts(Rule rule, Rete engine) {
        List<Object> facts = rule == null ? null : findFacts(rule, engine);
        return facts == null ? new ArrayList<>() : new ArrayList<>(facts);
    }

    /** The same, but null when no values were found; empty when the rule needs no facts. */
    public static List<Object> findFacts(Rule rule, Rete engine) {
        return new FactSearch(rule, engine).find();
    }

    public static String parseModuleName(Rule rule, Rete engine) {
        if (rule.getName().indexOf("::") > 0) {
            String text = rule.getName();
            String[] sp = text.split("::");
            return sp[0];
        }
        return null;
    }
}
