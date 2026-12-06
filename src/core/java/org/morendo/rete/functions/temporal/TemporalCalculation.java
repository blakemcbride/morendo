package org.morendo.rete.functions.temporal;

import org.morendo.rete.Rete;
import org.morendo.rete.Template;
import org.morendo.rule.Condition;
import org.morendo.rule.Defrule;
import org.morendo.rule.ObjectCondition;
import org.morendo.rule.TemplateValidation;
import org.morendo.rule.TemporalCondition;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Temporal Calculation is an utility for calculating the temporal distance for any given
 * deftemplate in a ruleset. The number of rules doesn't matter for the calculation.
 *
 * @author Peter Lin
 */
public class TemporalCalculation {

    /** */
    public TemporalCalculation() {}

    /**
     * <code>
     * The calculation implements the algorithm I provided in the blog
     * and in the temporal logic extension paper.
     * Hashtable ht = new Hashtable
     * foreach rule in the ruleset
     *   int td = -1 // in the beginning we assume no temporal pattern
     *   foreach condition element in the rule
     *     if the deftemplate isn't in the hashtable
     *       add the deftemplate to the hashtable
     *     if the condition is temporal
     *       td += temporal value
     *       if td > 0 and deftemplate temporal value &lt; td
     *         set the deftemplate temporal value = td
     *       end if
     *     end if
     *   end foreach
     *   if td equals -1
     *     foreach condition in the rule
     *       set deftemplate used by non-temporal rule to true
     *     end foreach
     *   end if
     * end foreach
     * </code>
     *
     * @return the templates the rules use, in order, each with its distance set
     */
    public Collection<Template> calculateDistance(Rete engine, Collection<?> rules) {
        Set<Template> templates = new LinkedHashSet<>();
        for (Object item : rules) {
            List<ObjectCondition> patterns = patterns((Defrule) item);
            for (ObjectCondition pattern : patterns) {
                if (templates.add(pattern.getTemplate())) {
                    pattern.getTemplate().setNonTemporalRules(false);
                }
            }
        }
        for (Object item : rules) {
            List<ObjectCondition> patterns = patterns((Defrule) item);
            long distance = 0;
            boolean temporal = false;
            for (ObjectCondition pattern : patterns) {
                if (pattern instanceof TemporalCondition element) {
                    temporal = true;
                    // we add the time as we iterate over the conditions
                    // this means the facts will stay in the network longer
                    distance +=
                            1000L
                                    * (element.getRelativeTime() > 0
                                            ? element.getRelativeTime()
                                            : element.getIntervalTime());
                    Template template = element.getTemplate();
                    if (distance > template.getTemporalDistance()) {
                        template.setTemporalDistance(distance);
                    }
                }
            }
            // this means the templates used in the rule are used by non-temporal rules
            // in that case, it means we can't calculate the absolute temporal distance
            if (!temporal) {
                for (ObjectCondition pattern : patterns) {
                    pattern.getTemplate().setNonTemporalRules(true);
                }
            }
        }
        return templates;
    }

    /** The rule's patterns, those of its groups included (a test was a ClassCastException). */
    private static List<ObjectCondition> patterns(Defrule rule) {
        List<ObjectCondition> patterns = new ArrayList<>();
        for (Condition condition : TemplateValidation.withGroupMembers(rule.getConditions())) {
            if (condition instanceof ObjectCondition pattern && pattern.getTemplate() != null) {
                patterns.add(pattern);
            }
        }
        return patterns;
    }
}
