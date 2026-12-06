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

import org.morendo.rete.BaseJoin;
import org.morendo.rete.BaseNode;
import org.morendo.rete.Binding;
import org.morendo.rete.Binding2;
import org.morendo.rete.Constants;
import org.morendo.rete.Fact;
import org.morendo.rete.Module;
import org.morendo.rete.Operator;
import org.morendo.rete.Rete;
import org.morendo.rete.Scope;
import org.morendo.rete.Template;
import org.morendo.rete.TerminalNode;
import org.morendo.rete.functions.time.AbstractTimeFunction;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * @author Peter Lin
 *     <p>A basic implementation of the Rule interface
 */
public class Defrule implements Rule, Scope {

    /** */
    protected String name = null;

    protected ArrayList<Condition> conditions = null;
    protected ArrayList<Action> actions = null;
    protected ArrayList<Action> modificationActions = null;
    protected ArrayList<BaseJoin> joins = null;
    protected int salience = 100;
    protected boolean auto = false;
    protected Complexity complex = null;
    protected boolean rememberMatch = true;
    protected boolean hashedMemory = true;

    /** by default noAgenda is false */
    protected boolean noAgenda = false;

    protected String version = "";
    protected Module themodule = null;
    protected Map<Object, Object> bindValues = new HashMap<>();
    private LinkedHashMap<String, Binding> bindings = new LinkedHashMap<>();
    private String comment = "";

    /** by default a rule is active, unless set to false */
    private boolean active = true;

    /** Be default, the rule is set to forward chaining */
    protected int direction = Constants.FORWARD_CHAINING;

    /** by default watch is off */
    protected boolean watch = false;

    /** default is set to zero */
    protected long effectiveDate = 0;

    /** default is set to zero */
    protected long expirationDate = 0;

    /** default for temporal activation is false */
    protected boolean temporalActivation = false;

    protected int costValue = 0;

    protected Fact[] triggerFacts = null;

    private TerminalNode terminalNode = null;

    /** For a rule produced by expanding an or group: the name of the written rule and the index. */
    private String orGroup = null;

    private int orIndex = 0;

    /** The rule as written, when the parser recorded it. */
    private String sourceText = null;

    private String bodyText = null;

    /** */
    @SuppressWarnings("this-escape") // the complexity object refers back to its rule
    public Defrule() {
        super();
        this.complex = ComplexityFactory.newInstance();
        this.complex.setRule(this);
        conditions = new ArrayList<>();
        actions = new ArrayList<>();
        joins = new ArrayList<>();
        modificationActions = new ArrayList<>();
    }

    public Defrule(String name) {
        this();
        this.name = name;
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rule.Rule#getName()
     */
    public String getName() {
        return name;
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rule.Rule#setName()
     */
    public void setName(String name) {
        this.name = name;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    /**
     * by default a rule should return true
     *
     * @return
     */
    public boolean isActive() {
        return this.active;
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rule.Rule#getWatch()
     */
    public boolean getWatch() {
        return watch;
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rule.Rule#setWatch(boolean)
     */
    public void setWatch(boolean watch) {
        this.watch = watch;
    }

    public boolean getAutoFocus() {
        return this.auto;
    }

    public void setAutoFocus(boolean auto) {
        this.auto = auto;
    }

    private long ordinal = 0;

    public long getOrdinal() {
        return this.ordinal;
    }

    public void setOrdinal(long ordinal) {
        this.ordinal = ordinal;
    }

    public int getSalience() {
        return this.salience;
    }

    public void setSalience(int sal) {
        boolean changed = this.salience != sal;
        this.salience = sal;
        if (changed && this.themodule != null) {
            // its activations have a new place on the agenda
            this.themodule.setStrategy(this.themodule.getStrategy());
        }
    }

    public String getComment() {
        return this.comment;
    }

    public void setComment(String text) {
        this.comment = text.substring(1, text.length() - 1);
    }

    public Complexity getComplexity() {
        return this.complex;
    }

    public void setComplexity(Complexity complexity) {
        this.complex = complexity;
    }

    public long getEffectiveDate() {
        return this.effectiveDate;
    }

    public long getExpirationDate() {
        return this.expirationDate;
    }

    public void setEffectiveDate(long mstime) {
        this.effectiveDate = mstime;
    }

    public void setExpirationDate(long mstime) {
        this.expirationDate = mstime;
    }

    public boolean getNoAgenda() {
        return this.noAgenda;
    }

    public void setNoAgenda(boolean agenda) {
        this.noAgenda = agenda;
    }

    public boolean getRememberMatch() {
        return this.rememberMatch;
    }

    public void setRememberMatch(boolean remember) {
        this.rememberMatch = remember;
    }

    public boolean getHashedMemory() {
        return hashedMemory;
    }

    public void setHashedMemory(boolean hashedMemory) {
        this.hashedMemory = hashedMemory;
    }

    public String getVersion() {
        return this.version;
    }

    public void setVersion(String ver) {
        if (ver != null) {
            this.version = ver;
        }
    }

    public int getCostValue() {
        return costValue;
    }

    public void setCostValue(int costValue) {
        this.costValue = costValue;
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rule.Rule#addCondition(woolfel.engine.rule.Condition)
     */
    public void addCondition(Condition cond) {
        conditions.add(cond);
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rule.Rule#addAction(woolfel.engine.rule.Action)
     */
    public void addAction(Action act) {
        actions.add(act);
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rule.Rule#getConditions()
     */
    public Condition[] getConditions() {
        Condition[] cond = new Condition[conditions.size()];
        conditions.toArray(cond);
        return cond;
    }

    /* (non-Javadoc)
     * @see woolfel.engine.rule.Rule#getActions()
     */
    public Action[] getActions() {
        Action[] acts = new Action[actions.size()];
        actions.toArray(acts);
        return acts;
    }

    public Action[] getModificationActions() {
        Action[] acts = new Action[modificationActions.size()];
        modificationActions.toArray(acts);
        return acts;
    }

    public void addModificationAction(Action act) {
        this.modificationActions.add(act);
    }

    public void setModule(Module mod) {
        this.themodule = mod;
    }

    public Module getModule() {
        return this.themodule;
    }

    /** add join nodes to the rule */
    public void addJoinNode(BaseJoin node) {
        this.joins.add(node);
    }

    /** get the array of join nodes */
    public List<BaseJoin> getJoins() {
        return this.joins;
    }

    public TerminalNode getTerminalNode() {
        return this.terminalNode;
    }

    public String getOrGroup() {
        return this.orGroup;
    }

    public int getOrIndex() {
        return this.orIndex;
    }

    public void setOrGroup(String group, int index) {
        this.orGroup = group;
        this.orIndex = index;
    }

    public String getSourceText() {
        return this.sourceText;
    }

    public void setSourceText(String text) {
        this.sourceText = text;
    }

    /** The conditions and actions as they were written, laid out; null for a rule made in Java. */
    public String getBodyText() {
        return this.bodyText;
    }

    public void setBodyText(String text) {
        this.bodyText = text;
    }

    public void setTerminalNode(TerminalNode node) {
        this.terminalNode = node;
    }

    public BaseNode getLastNode() {
        if (this.joins.size() > 0) {
            return this.joins.get(this.joins.size() - 1);
        } else if (conditions.size() > 0) {
            // this means there's only 1 ConditionalElement, so the conditions
            // only has 1 element. in all other cases, there will be atleast
            // 1 join node
            Condition c = this.conditions.get(0);
            if (c instanceof ObjectCondition objectCondition) {
                return (objectCondition).getLastNode();
            } else if (c instanceof TestCondition testCondition) {
                return (testCondition).getTestNode();
            } else if (c instanceof ForallCondition forall) {
                return forall.getLastNode();
            } else if (c instanceof NotAndCondition group) {
                return group.getLastNode();
            }
            return null;
        } else {
            return null;
        }
    }

    /** the current implementation simply replaces the existing value if one already exists. */
    public void setBindingValue(Object key, Object value) {
        this.bindValues.put(key, value);
    }

    /** return the value associated with the binding */
    public Object getBindingValue(Object key) {
        Object val = this.bindValues.get(key);
        if (val == null) {
            Binding bd = this.bindings.get(key);
            if (bd != null) {
                Fact left = this.triggerFacts[bd.getLeftRow()];
                if (bd.getIsObjectVar()) {
                    val = left.base();
                } else {
                    val = left.getSlotValue(bd.getLeftIndex());
                }
            }
        }
        return val;
    }

    public void setBindingValue(String name, Object value) {
        this.bindValues.put(name, value);
    }

    public void unbind(String name) {
        this.bindValues.remove(name);
    }

    public boolean isRebound(String name) {
        return this.bindValues.containsKey(name);
    }

    public boolean isBound(String name) {
        return this.bindValues.containsKey(name) || this.bindings.containsKey(name);
    }

    /**
     * This should be called when the action is being fired. after the rule actions are executed,
     * the trigger facts should be reset. The primary downside of this design decision is it won't
     * work well with multi- threaded parallel execution. Since Sumatra has no plans for
     * implementing parallel execution using multi-threading, the design is not an issue.
     * Implementing multi-threaded parallel execution isn't desirable and has been proven to be too
     * costly. A better approach is to queue assert retract and process them in sequence.
     */
    public void setTriggerFacts(Fact[] facts) {
        this.triggerFacts = facts;
        // a firing starts with no variables bound by (bind): those of the last firing are gone
        this.bindValues.clear();
    }

    /** reset the trigger facts after all the actions have executed. */
    public void resetTriggerFacts() {
        this.triggerFacts = null;
    }

    public Fact[] getTriggerFacts() {
        return this.triggerFacts;
    }

    /**
     * Method will only add the binding if it doesn't already exist.
     *
     * @param bind
     */
    public void addBinding(String key, Binding bind) {
        if (!this.bindings.containsKey(key)) {
            this.bindings.put(key, bind);
        }
    }

    /**
     * Return the Binding matching the variable name
     *
     * @param varName
     * @return
     */
    public Binding getBinding(String varName) {
        return this.bindings.get(varName);
    }

    /** Removes the Binding of a variable and returns it, or null when there is none. */
    public Binding removeBinding(String varName) {
        return this.bindings.remove(varName);
    }

    /**
     * Get a copy of the Binding using the variable name
     *
     * @param varName
     * @return
     */
    public Binding copyBinding(String varName) {
        Binding b = getBinding(varName);
        if (b != null) {
            Binding b2 = (Binding) b.clone();
            return b2;
        } else {
            return null;
        }
    }

    public Binding copyPredicateBinding(String varName, Operator operator) {
        Object value = this.bindings.get(varName);
        if (value != null) {
            if (value instanceof Binding2 b) {
                Binding2 b2 = new Binding2(operator);
                b2.setLeftRow(b.getLeftRow());
                b2.setLeftIndex(b.getLeftIndex());
                b2.setVarName(b.getVarName());
                b2.setQueryValue(b.getQueryValue());
                b2.setRightIndex(b.getRightIndex());
                return b2;
            } else {
                Binding b = (Binding) value;
                Binding2 b2 = new Binding2(operator);
                b2.setLeftRow(b.getLeftRow());
                b2.setLeftIndex(b.getLeftIndex());
                b2.setVarName(b.getVarName());
                b2.setRightIndex(b.getRightIndex());
                return b2;
            }
        } else {
            return null;
        }
    }

    /**
     * The method will return the Bindings in the order they were added to the utility.
     *
     * @return
     */
    public Iterator<Binding> getBindingIterator() {
        return this.bindings.values().iterator();
    }

    /**
     * Returns the number of unique bindings. If a binding is used multiple times to join several
     * facts, it is only counted once.
     *
     * @return
     */
    public int getBindingCount() {
        return this.bindings.size();
    }

    public void resolveTemplates(Rete engine) {
        this.resolveConditionTemplates(engine, this.getConditions());
    }

    private void resolveConditionTemplates(Rete engine, Condition[] cnds) {
        for (int idx = 0; idx < cnds.length; idx++) {
            Condition cnd = cnds[idx];
            if (cnd instanceof ObjectCondition oc) {
                Template dft = engine.findTemplate(oc.getTemplateName());
                if (dft != null) {
                    oc.setTemplate(dft);
                }
            } else if (cnd instanceof ExistCondition exc) {
                Template dft = engine.findTemplate(exc.getTemplateName());
                if (dft != null) {
                    exc.setTemplate(dft);
                }
            } else if (cnd instanceof TemporalCondition tempc) {
                Template dft = engine.findTemplate(tempc.getTemplateName());
                if (dft != null) {
                    tempc.setTemplate(dft);
                }
            } else if (cnd instanceof AndCondition andCondition) {
                resolveConditionTemplates(engine, (andCondition).getConditions());
            } else if (cnd instanceof ForallCondition forall) {
                Condition[] inner = new Condition[forall.getRest().size() + 1];
                inner[0] = forall.getFirst();
                for (int i = 0; i < forall.getRest().size(); i++) {
                    inner[i + 1] = forall.getRest().get(i);
                }
                resolveConditionTemplates(engine, inner);
            } else if (cnd instanceof NotAndCondition group) {
                resolveConditionTemplates(engine, group.getConditions());
            }
        }
    }

    public void setRuleProperties(List<?> props) {
        Iterator<?> itr = props.iterator();
        while (itr.hasNext()) {
            RuleProperty declaration = (RuleProperty) itr.next();
            if (declaration.getName().equals(RuleProperty.AUTO_FOCUS)) {
                setAutoFocus(declaration.getBooleanValue());
            } else if (declaration.getName().equals(RuleProperty.SALIENCE)) {
                setSalience(declaration.getIntValue());
            } else if (declaration.getName().equals(RuleProperty.VERSION)) {
                setVersion(declaration.getValue());
            } else if (declaration.getName().equals(RuleProperty.REMEMBER_ALPHA)) {
                setRememberMatch(declaration.getBooleanValue());
            } else if (declaration.getName().equals(RuleProperty.NO_AGENDA)) {
                setNoAgenda(declaration.getBooleanValue());
            } else if (declaration.getName().equals(RuleProperty.EFFECTIVE_DATE)) {
                this.effectiveDate = dateOf(declaration);
            } else if (declaration.getName().equals(RuleProperty.EXPIRATION_DATE)) {
                this.expirationDate = dateOf(declaration);
            } else if (declaration.getName().equals(RuleProperty.TEMPORAL_ACTIVATION)) {
                this.temporalActivation = declaration.getBooleanValue();
            } else if (declaration.getName().equals(RuleProperty.HASHED_MEMORY)) {
                this.hashedMemory = declaration.getBooleanValue();
            } else if (declaration.getName().equals(RuleProperty.DIRECTION)) {
                setChainingDirection(declaration.getValue());
            }
        }
    }

    private long dateOf(RuleProperty declaration) {
        try {
            return getDateTime(declaration.getValue());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "rule " + this.name + ": " + declaration.getName() + " " + e.getMessage());
        }
    }

    /** The pattern of effective-date and expiration-date: month/day/year hour:minute. */
    public static final String DATE_PATTERN = "MM/dd/yyyy HH:mm";

    public String getChainingDirection() {
        return this.direction == Constants.BACKWARD_CHAINING ? "backward" : "forward";
    }

    public void setChainingDirection(String value) {
        this.direction =
                "backward".equalsIgnoreCase(value)
                        ? Constants.BACKWARD_CHAINING
                        : Constants.FORWARD_CHAINING;
    }

    public static String formatDateTime(long time) {
        return new java.text.SimpleDateFormat(DATE_PATTERN).format(new java.util.Date(time));
    }

    /** As {@link #DATE_PATTERN}, the leading zeros optional; no February 30. */
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("M/d/uuuu H:mm").withResolverStyle(ResolverStyle.STRICT);

    /**
     * The time of an effective-date or expiration-date: month/day/year hour:minute or an ISO-8601
     * date or time, in the system's time zone unless it names one. 0, no limit, for no text; any
     * other text is an error (it meant no limit too, and a 30th of February was in March).
     */
    public static long getDateTime(String date) {
        if (date == null || date.isEmpty()) {
            return 0;
        }
        try {
            return LocalDateTime.parse(date.trim(), DATE_FORMAT)
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli();
        } catch (DateTimeParseException e) {
            Instant iso = AbstractTimeFunction.parse(date.trim());
            if (iso == null) {
                throw new IllegalArgumentException(
                        "\"" + date + "\" is not a date, written " + DATE_PATTERN);
            }
            return iso.toEpochMilli();
        }
    }

    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        buf.append("(defrule " + this.name);
        if (this.comment != null && !this.comment.isEmpty()) {
            // the text between the quotes as written, escapes included
            buf.append(" \"" + this.comment + "\"");
        }
        buf.append(Constants.LINEBREAK);
        // now print out the rule properties, in the form the parser accepts
        buf.append("  (declare (salience " + this.salience + ")");
        if (this.auto) {
            buf.append(" (auto-focus true)");
        }
        if (this.version != null && this.version.length() > 0) {
            buf.append(" (rule-version " + this.version + ")");
        }
        buf.append(" (remember-alpha " + this.rememberMatch + ")");
        if (this.effectiveDate > 0) {
            buf.append(" (effective-date \"" + formatDateTime(this.effectiveDate) + "\")");
        }
        if (this.expirationDate > 0) {
            buf.append(" (expiration-date \"" + formatDateTime(this.expirationDate) + "\")");
        }
        buf.append(
                " (chaining-direction "
                        + getChainingDirection()
                        + ")"
                        + Constants.LINEBREAK
                        + "           (no-agenda "
                        + this.noAgenda
                        + ") (temporal-activation "
                        + this.temporalActivation
                        + ") )"
                        + Constants.LINEBREAK);
        if (this.bodyText != null) {
            buf.append(this.bodyText);
        } else {
            appendBody(buf);
        }
        buf.append(")" + Constants.LINEBREAK);
        buf.append(";; topology-cost: " + this.costValue + Constants.LINEBREAK);
        return buf.toString();
    }

    /** The conditions and actions of a rule that was not parsed, from its objects. */
    private void appendBody(StringBuilder buf) {
        for (int idx = 0; idx < this.conditions.size(); idx++) {
            Condition c = this.conditions.get(idx);
            buf.append(c.toPPString());
        }
        buf.append("=>" + Constants.LINEBREAK);
        // now append the actions
        for (int idx = 0; idx < this.actions.size(); idx++) {
            Action ac = this.actions.get(idx);
            buf.append(ac.toPPString());
        }
        if (this.modificationActions.size() > 0) {
            buf.append("<<=" + Constants.LINEBREAK);
            for (int idx = 0; idx < this.modificationActions.size(); idx++) {
                Action ac = this.modificationActions.get(idx);
                buf.append(ac.toPPString());
            }
        }
    }

    public void clear() {
        for (Condition cond : this.conditions) {
            cond.clear();
        }
        this.joins.clear();
    }

    /** TODO need to finish implementing the clone method */
    public Object clone() {
        Defrule cl = new Defrule(this.name);
        return cl;
    }

    public boolean isTemporalActivation() {
        return temporalActivation;
    }

    public void setTemporalActivation(boolean temporalActivation) {
        this.temporalActivation = temporalActivation;
    }
}
