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

import org.morendo.rete.BaseSlot;
import org.morendo.rete.Deffact;
import org.morendo.rete.Function;
import org.morendo.rete.FunctionParam2;
import org.morendo.rete.Messages;
import org.morendo.rete.Rete;
import org.morendo.rete.Slot;
import org.morendo.rete.SlotParam;
import org.morendo.rete.Template;
import org.morendo.rete.ValueParam;
import org.morendo.rete.functions.ShellFunction;
import org.morendo.rete.functions.control.BreakCheck;
import org.morendo.rule.util.GenerateFacts;

/**
 * Template validation will check the templates of the rule and make sure they are valid. If it
 * isn't, validate(Rule) will return false and provide details.
 *
 * @author Peter Lin
 */
public class TemplateValidation implements Analysis {

    /** */
    private Rete engine = null;

    private ErrorSummary error = null;
    private WarningSummary warning = null;

    public static final String INVALID_SLOT =
            Messages.getString("CompilerProperties.invalid.slot"); // $NON-NLS-1$
    public static final String INVALID_TEMPLATE =
            Messages.getString("CompilerProperties.invalid.template"); // $NON-NLS-1$
    public static final String INVALID_FUNCTION =
            Messages.getString("CompilerProperties.invalid.function"); // $NON-NLS-1$
    public static final String NO_FUNCTION =
            Messages.getString("CompilerProperties.no.function"); // $NON-NLS-1$
    public static final String NO_MODULE =
            Messages.getString("CompilerProperties.no.module"); // $NON-NLS-1$

    /** */
    public TemplateValidation(Rete engine) {
        this.engine = engine;
    }

    public Summary getErrors() {
        return this.error;
    }

    public void reset() {
        this.error = null;
        this.warning = null;
    }

    public Summary getWarnings() {
        return this.warning;
    }

    /** The conditions, followed by the members of every (not (and ...)) group among them. */
    public static Condition[] withGroupMembers(Condition[] cnds) {
        java.util.List<Condition> all = new java.util.ArrayList<>();
        for (Condition cnd : cnds) {
            all.add(cnd);
            if (cnd instanceof NotAndCondition group) {
                all.addAll(java.util.List.of(withGroupMembers(group.getConditions())));
            } else if (cnd instanceof ForallCondition forall) {
                // the forall's patterns are checked like any other
                all.add(forall.getFirst());
                all.addAll(forall.getRest());
            } else if (cnd instanceof AndCondition and) {
                all.addAll(java.util.List.of(withGroupMembers(and.getConditions())));
            }
        }
        return all.toArray(new Condition[0]);
    }

    /** Checks the templates, slots and functions of a query, as those of a rule. */
    public int analyze(Query query) {
        this.error = new ErrorSummary();
        this.warning = new WarningSummary();
        return analyze(query.getName(), query.getConditions());
    }

    private int analyze(String owner, Condition[] conditions) {
        int result = Analysis.VALIDATION_PASSED;
        Condition[] cnds = withGroupMembers(conditions);
        for (int idx = 0; idx < cnds.length; idx++) {
            Condition cnd = cnds[idx];
            if (cnd instanceof ObjectCondition oc) {
                Template dft = oc.getTemplate();
                if (dft != null) {
                    Constraint[] cntrs = oc.getConstraints();
                    for (int idy = 0; idy < cntrs.length; idy++) {
                        Constraint cons = cntrs[idy];
                        boolean factBinding =
                                cons instanceof BoundConstraint fb && fb.isObjectBinding;
                        if (!factBinding
                                && !(cons instanceof LiteralConstraint)
                                && !(cons instanceof BoundConstraint)
                                && !(cons instanceof PredicateConstraint)
                                && dft.getSlot(cons.getName()) == null) {
                            // | and & literals on a slot the template lacks used to be dropped
                            this.error.addMessage(
                                    INVALID_SLOT + " " + cons.getName() + " slot does not exist.");
                            result = Analysis.VALIDATION_FAILED;
                        }
                        if (cons instanceof LiteralConstraint) {
                            BaseSlot sl = dft.getSlot(cons.getName());
                            if (sl == null) {
                                this.error.addMessage(
                                        INVALID_SLOT
                                                + " "
                                                + cons.getName()
                                                + " slot does not exist.");
                                result = Analysis.VALIDATION_FAILED;
                            }
                        } else if (cons instanceof BoundConstraint bc) {
                            if (!bc.isObjectBinding) {
                                BaseSlot sl = dft.getSlot(bc.getName());
                                if (sl == null) {
                                    this.error.addMessage(
                                            INVALID_SLOT
                                                    + " "
                                                    + cons.getName()
                                                    + " slot does not exist.");
                                    result = Analysis.VALIDATION_FAILED;
                                }
                            }
                        } else if (cons instanceof PredicateConstraint pc) {
                            if (dft.getSlot(pc.getName()) == null) {
                                this.error.addMessage(
                                        INVALID_SLOT
                                                + " "
                                                + cons.getName()
                                                + " slot does not exist.");
                                result = Analysis.VALIDATION_FAILED;
                            }
                            if (pc.getFunctionName() != null
                                    && engine.findFunction(pc.getFunctionName()) == null) {
                                // a misspelled function used to be accepted and the test dropped
                                addInvalidFunctionError(owner + "::" + pc.getFunctionName());
                                result = Analysis.VALIDATION_FAILED;
                            }
                            if (!knownCalls(pc.getParameters())) {
                                result = Analysis.VALIDATION_FAILED;
                            }
                        } else if (cons instanceof MultifieldConstraint sequence) {
                            for (MultifieldConstraint.Element element : sequence.getElements()) {
                                for (Constraint field : element.constraints()) {
                                    if (field instanceof PredicateConstraint pc) {
                                        boolean known = knownCall(pc.getFunctionName());
                                        if (!knownCalls(pc.getParameters()) || !known) {
                                            result = Analysis.VALIDATION_FAILED;
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    this.error.addMessage(
                            INVALID_TEMPLATE
                                    + " "
                                    + oc.getTemplateName()
                                    + " template does not exist.");
                    result = Analysis.VALIDATION_FAILED;
                }
            } else if (cnd instanceof TestCondition tc) {
                if (tc.getFunction() == null) {
                    this.error.addMessage(NO_FUNCTION);
                    result = Analysis.VALIDATION_FAILED;
                } else {
                    Function f = tc.getFunction();
                    if (engine.findFunction(f.getName()) == null) {
                        addInvalidFunctionError(f.getName());
                        result = Analysis.VALIDATION_FAILED;
                    }
                    if (f instanceof ShellFunction call && !knownCalls(call.getParameters())) {
                        result = Analysis.VALIDATION_FAILED;
                    }
                }
            } else if (cnd instanceof ExistCondition) {

            }
        }
        return result;
    }

    public int analyze(Rule rule) {
        this.error = new ErrorSummary();
        this.warning = new WarningSummary();
        this.checkForModule(rule);
        int result = analyze(rule.getName(), rule.getConditions());
        // now we check the Right-hand side
        Action[] acts = rule.getActions();
        for (int idx = 0; idx < acts.length; idx++) {
            Action act = acts[idx];
            if (act instanceof FunctionAction fa) {
                if (engine.findFunction(fa.getFunctionName()) == null) {
                    addInvalidFunctionError(fa.getFunctionName());
                    result = Analysis.VALIDATION_FAILED;
                }
                if (!knownCalls(fa.getParameters())) {
                    result = Analysis.VALIDATION_FAILED;
                }
            }
        }
        // a break no loop encloses: refused, as in CLIPS (it ended the rule's actions)
        if (BreakCheck.hasStrayBreak(acts)
                || BreakCheck.hasStrayBreak(rule.getModificationActions())) {
            this.error.addMessage(BreakCheck.MESSAGE);
            result = Analysis.VALIDATION_FAILED;
        }
        return result;
    }

    private boolean knownCall(String name) {
        if (engine.findFunction(name) == null) {
            addInvalidFunctionError(name);
            return false;
        }
        return true;
    }

    /**
     * Whether the calls among the parameters, at any depth and in the slots of a fact to assert,
     * are of functions there are. (Only the outermost call was looked at; a misspelled one inside
     * it was an error when the rule fired.)
     */
    private boolean knownCalls(Object parameter) {
        boolean known = true;
        if (parameter instanceof FunctionParam2 call) {
            known = knownCall(call.getFunctionName());
            known &= knownCalls(call.getParameters());
        } else if (parameter instanceof Object[] several) {
            for (Object one : several) {
                known &= knownCalls(one);
            }
        } else if (parameter instanceof java.util.List<?> several) {
            for (Object one : several) {
                known &= knownCalls(one);
            }
        } else if (parameter instanceof ValueParam value) {
            known = knownCalls(value.getValue());
        } else if (parameter instanceof SlotParam slot) {
            known = knownCalls(slot.getSlotValue());
        } else if (parameter instanceof Slot slot) {
            known = knownCalls(slot.getValue());
        } else if (parameter instanceof Deffact fact) {
            for (BaseSlot slot : fact.getDeftemplate().getAllSlots()) {
                known &= knownCalls(fact.getSlotValue(slot.getId()));
            }
        }
        return known;
    }

    protected void checkForModule(Rule rule) {
        if (rule.getName().indexOf("::") > 0) {
            String modname = GenerateFacts.parseModuleName(rule, this.engine);
            if (engine.findModule(modname) == null) {
                // add an error
                this.error.addMessage(NO_MODULE);
            }
        }
    }

    public void addInvalidFunctionError(String name) {
        this.error.addMessage(INVALID_FUNCTION + " " + name + " does not exist.");
    }
}
