/*
 * Copyright 2002-2009 Peter Lin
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
package org.morendo.rete.functions;

import org.morendo.rete.BaseSlot;
import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Deffact;
import org.morendo.rete.Fact;
import org.morendo.rete.Function;
import org.morendo.rete.FunctionGroup;
import org.morendo.rete.Module;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.Symbol;
import org.morendo.rete.ValueType;
import org.morendo.rete.exception.FunctionException;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Peter Lin
 *     <p>RuleEngineFunction is responsible for loading all the rule functions related to engine
 *     operation.
 */
public class RuleEngineFunctions implements FunctionGroup {

    /** */
    private ArrayList<Function> funcs = new ArrayList<>();

    public RuleEngineFunctions() {
        super();
    }

    public String getName() {
        return (RuleEngineFunctions.class.getSimpleName());
    }

    private void add(Rete engine, Function function) {
        engine.declareFunction(function);
        this.funcs.add(function);
    }

    /** The CLIPS 6.4 focus, fact and fact-set functions added in 3.2.0. */
    private void loadClipsFunctions(Rete engine) {
        add(
                engine,
                new SimpleFunction(
                        "get-focus",
                        ValueType.SYMBOL,
                        "(get-focus)\n The module in focus.",
                        (e, p) -> Symbol.of(e.getCurrentFocus().getModuleName())));
        add(
                engine,
                new SimpleFunction(
                        "get-focus-stack",
                        ValueType.ARRAY,
                        "(get-focus-stack)\n The modules of the focus stack, the focus first.",
                        (e, p) -> focusStack(e).toArray()));
        add(
                engine,
                new SimpleFunction(
                        "list-focus-stack",
                        ValueType.OBJECT,
                        "(list-focus-stack)\n Prints the focus stack, the focus first.",
                        (e, p) -> {
                            for (Symbol module : focusStack(e)) {
                                e.writeMessage(module + Constants.LINEBREAK, "t");
                            }
                            return new DefaultReturnVector();
                        }));
        add(
                engine,
                new SimpleFunction(
                        "pop-focus",
                        ValueType.OBJECT,
                        "(pop-focus)\n Takes the focus off the stack and returns its name;"
                                + " FALSE when it is the only module on the stack.",
                        (e, p) -> {
                            String focus = e.getCurrentFocus().getModuleName();
                            return e.getWorkingMemory().popFocus()
                                    ? Symbol.of(focus)
                                    : Boolean.FALSE;
                        }));
        add(
                engine,
                new SimpleFunction(
                        "clear-focus-stack",
                        ValueType.OBJECT,
                        "(clear-focus-stack)\n Empties the focus stack, leaving MAIN in focus.",
                        (e, p) -> {
                            e.getWorkingMemory().resetFocus();
                            return new DefaultReturnVector();
                        }));
        add(
                engine,
                new SimpleFunction(
                        "set-current-module",
                        ValueType.SYMBOL,
                        "(set-current-module <module>)\n Makes the module current (here: the"
                                + " focus) and returns the previous one.",
                        (e, p) -> {
                            String previous = e.getCurrentFocus().getModuleName();
                            String name = arg(e, p, 0, "set-current-module").toString();
                            if (e.getWorkingMemory().findModule(name) == null) {
                                throw new IllegalArgumentException(
                                        "set-current-module: unknown module " + name);
                            }
                            e.setFocus(name);
                            return Symbol.of(previous);
                        }));
        add(
                engine,
                new SimpleFunction(
                        "ppfact",
                        ValueType.OBJECT,
                        "(ppfact <fact> [<logical-name>])\n Prints the fact one slot to a line.",
                        (e, p) -> {
                            if (p.length == 0) {
                                throw new IllegalArgumentException("ppfact: expected a fact");
                            }
                            Fact fact = FactLookup.find(e, p[0]);
                            if (fact == null) {
                                throw new IllegalArgumentException("ppfact: no such fact");
                            }
                            String router =
                                    p.length > 1
                                            ? p[1].getValue(e, ValueType.STRING).toString()
                                            : "t";
                            String text =
                                    fact instanceof Deffact deffact
                                            ? deffact.toPrettyString()
                                            : fact.toFactString();
                            e.writeMessage(text + Constants.LINEBREAK, router);
                            return new DefaultReturnVector();
                        }));
        add(
                engine,
                new SimpleFunction(
                        "fact-slot-names",
                        ValueType.ARRAY,
                        "(fact-slot-names <fact>)\n The names of the fact's slots.",
                        (e, p) -> {
                            Fact fact = p.length == 0 ? null : FactLookup.find(e, p[0]);
                            if (fact == null) {
                                return Boolean.FALSE;
                            }
                            List<Symbol> names = new ArrayList<>();
                            for (BaseSlot slot : fact.getDeftemplate().getAllSlots()) {
                                names.add(Symbol.of(slot.getName()));
                            }
                            return names.toArray();
                        }));
        add(
                engine,
                new SimpleFunction(
                        "assert-string",
                        ValueType.STRING,
                        "(assert-string <string>)\n Asserts the fact the string writes,"
                                + " \"(order (id 1))\"; returns its id.",
                        (e, p) ->
                                new EvalFunction()
                                        .eval(
                                                e,
                                                "(assert " + arg(e, p, 0, "assert-string") + ")")));
        add(
                engine,
                new SimpleFunction(
                        "funcall",
                        ValueType.OBJECT,
                        "(funcall <function-name> <argument>*)\n Calls the named function with"
                                + " the arguments.",
                        (e, p) -> {
                            String name = arg(e, p, 0, "funcall").toString();
                            Function function = e.findFunction(name);
                            if (function == null) {
                                throw new IllegalArgumentException("unknown function: " + name);
                            }
                            return function.executeFunction(
                                    e, java.util.Arrays.copyOfRange(p, 1, p.length));
                        }));
        for (FactSetFunction.Kind kind : FactSetFunction.Kind.values()) {
            add(engine, new FactSetFunction(kind));
        }
    }

    /** The modules of the focus stack as symbols, the focus first. */
    private static List<Symbol> focusStack(Rete engine) {
        List<Symbol> names = new ArrayList<>();
        for (Module module : engine.getWorkingMemory().getFocusStack()) {
            names.add(Symbol.of(module.getModuleName()));
        }
        return names;
    }

    /** Argument {@code index} as text (a symbol's name), or an error naming the function. */
    private static Object arg(Rete engine, Parameter[] params, int index, String function) {
        if (params.length <= index) {
            throw new IllegalArgumentException(function + ": too few arguments");
        }
        Object value = params[index].getValue(engine, ValueType.STRING);
        if (value == null) {
            throw new IllegalArgumentException(function + ": argument " + (index + 1) + " is nil");
        }
        return value;
    }

    public void loadFunctions(Rete engine) {
        try {
            AndFunction and = new AndFunction();
            engine.declareFunction(and);
            funcs.add(and);
            AssertFunction assrt = new AssertFunction();
            engine.declareFunction(assrt);
            funcs.add(assrt);
            AssertTemporalFunction assertTemporal = new AssertTemporalFunction();
            engine.declareFunction(assertTemporal);
            funcs.add(assertTemporal);
            AnyEqFunction anyeq = new AnyEqFunction();
            engine.declareFunction(anyeq);
            funcs.add(anyeq);
            BindFunction bindf = new BindFunction();
            engine.declareFunction(bindf);
            funcs.add(bindf);
            ClearFunction clr = new ClearFunction();
            engine.declareFunction(clr);
            funcs.add(clr);
            DefglobalFunction defgbl = new DefglobalFunction();
            engine.declareFunction(defgbl);
            funcs.add(defgbl);
            DefmoduleFunction dmod = new DefmoduleFunction();
            engine.declareFunction(dmod);
            funcs.add(dmod);
            DefruleFunction drule = new DefruleFunction();
            engine.declareFunction(drule);
            funcs.add(drule);
            DefstrategyFunction dstrat = new DefstrategyFunction();
            engine.declareFunction(dstrat);
            funcs.add(dstrat);
            DeftemplateFunction dtemp = new DeftemplateFunction();
            engine.declareFunction(dtemp);
            funcs.add(dtemp);
            DuplicateFunction dupe = new DuplicateFunction();
            engine.declareFunction(dupe);
            funcs.add(dupe);
            EchoFunction efunc = new EchoFunction();
            engine.declareFunction(efunc);
            funcs.add(efunc);
            EqFunction eq = new EqFunction();
            engine.declareFunction(eq);
            funcs.add(eq);
            EvalFunction eval = new EvalFunction();
            engine.declareFunction(eval);
            funcs.add(eval);
            ExitFunction ext = new ExitFunction();
            engine.declareFunction(ext);
            funcs.add(ext);
            FactCountFunction fcount = new FactCountFunction();
            engine.declareFunction(fcount);
            funcs.add(fcount);
            FactIdFunction fidfun = new FactIdFunction();
            engine.declareFunction(fidfun);
            funcs.add(fidfun);
            FactsFunction ffun = new FactsFunction();
            engine.declareFunction(ffun);
            funcs.add(ffun);
            FireFunction fire = new FireFunction();
            engine.declareFunction(fire);
            funcs.add(fire);
            FocusFunction focus = new FocusFunction();
            engine.declareFunction(focus);
            funcs.add(focus);
            GetCurrentModuleFunction gcmf = new GetCurrentModuleFunction();
            engine.declareFunction(gcmf);
            funcs.add(gcmf);
            GetStrategyFunction gsf = new GetStrategyFunction();
            engine.declareFunction(gsf);
            funcs.add(gsf);
            LazyAgendaFunction laf = new LazyAgendaFunction();
            engine.declareFunction(laf);
            funcs.add(laf);
            ListDirectoryFunction ldir = new ListDirectoryFunction();
            engine.declareFunction(ldir);
            funcs.add(ldir);
            ListFunctionsFunction lffnc = new ListFunctionsFunction();
            engine.declareFunction(lffnc);
            engine.declareFunction(ListFunctionsFunction.FUNCTIONS, lffnc);
            funcs.add(lffnc);
            ListMeasuresFunction listmsr = new ListMeasuresFunction();
            engine.declareFunction(listmsr);
            funcs.add(listmsr);
            ListTemplatesFunction listTemp = new ListTemplatesFunction();
            engine.declareFunction(listTemp);
            engine.declareFunction(ListTemplatesFunction.TEMPLATES, listTemp);
            funcs.add(listTemp);
            LoadFunctionsFunction loadfunc = new LoadFunctionsFunction();
            engine.declareFunction(loadfunc);
            funcs.add(loadfunc);
            LoadFunctionGroupFunction loadfg = new LoadFunctionGroupFunction();
            engine.declareFunction(loadfg);
            funcs.add(loadfg);
            UsageFunction usage = new UsageFunction();
            engine.declareFunction(usage);
            funcs.add(usage);
            ModifyFunction mod = new ModifyFunction();
            engine.declareFunction(mod);
            funcs.add(mod);
            ModulesFunction modules = new ModulesFunction();
            engine.declareFunction(modules);
            funcs.add(modules);
            OrFunction or = new OrFunction();
            engine.declareFunction(or);
            funcs.add(or);
            PPrintRuleFunction pprule = new PPrintRuleFunction();
            engine.declareFunction(pprule);
            funcs.add(pprule);
            PPrintTemplateFunction pptemp = new PPrintTemplateFunction();
            engine.declareFunction(pptemp);
            funcs.add(pptemp);
            PrintProfileFunction pproff = new PrintProfileFunction();
            engine.declareFunction(pproff);
            funcs.add(pproff);
            ProfileFunction proff = new ProfileFunction();
            engine.declareFunction(proff);
            funcs.add(proff);
            ResetFunction resetf = new ResetFunction();
            engine.declareFunction(resetf);

            for (Function f :
                    new Function[] {
                        new DeffactsFunction(),
                        new ListDeffactsFunction(),
                        new PPDeffactsFunction(),
                        new UndeffactsFunction(),
                        new FactSlotValueFunction(),
                        new FactExistpFunction(),
                        new FactRelationFunction(),
                        new FactIndexFunction(),
                        new AgendaFunction(),
                        new RefreshFunction(),
                        new GensymFunction(false),
                        new GensymFunction(true),
                        new SetgenFunction(),
                        new SystemFunction()
                    }) {
                engine.declareFunction(f);
                funcs.add(f);
            }
            funcs.add(resetf);
            ResetFactsFunction resetff = new ResetFactsFunction();
            engine.declareFunction(resetff);
            funcs.add(resetff);
            ResetObjectsFunction resetof = new ResetObjectsFunction();
            engine.declareFunction(resetof);
            funcs.add(resetof);
            RetractFunction rtract = new RetractFunction();
            engine.declareFunction(rtract);
            funcs.add(rtract);
            RulesFunction rf = new RulesFunction();
            engine.declareFunction(rf);
            engine.declareFunction(RulesFunction.RULES, rf);
            funcs.add(rf);
            SaveFactsFunction savefacts = new SaveFactsFunction();
            engine.declareFunction(savefacts);
            funcs.add(savefacts);
            SetFocusFunction setfoc = new SetFocusFunction();
            engine.declareFunction(setfoc);
            funcs.add(setfoc);
            SetStrategyFunction setstrat = new SetStrategyFunction();
            engine.declareFunction(setstrat);
            funcs.add(setstrat);
            SpoolFunction spool = new SpoolFunction();
            engine.declareFunction(spool);
            engine.declareFunction(SpoolFunction.DRIBBLE, spool);
            funcs.add(spool);
            UnDefruleFunction udrule = new UnDefruleFunction();
            engine.declareFunction(udrule);
            funcs.add(udrule);
            UnDeftemplateFunction udt = new UnDeftemplateFunction();
            engine.declareFunction(udt);
            funcs.add(udt);
            DeriveTemplatesFunction derive = new DeriveTemplatesFunction();
            engine.declareFunction(derive);
            funcs.add(derive);
            UnWatchFunction uwatchf = new UnWatchFunction();
            engine.declareFunction(uwatchf);
            funcs.add(uwatchf);
            UnProfileFunction uproff = new UnProfileFunction();
            engine.declareFunction(uproff);
            funcs.add(uproff);
            VersionFunction ver = new VersionFunction();
            engine.declareFunction(ver);
            funcs.add(ver);
            WatchFunction watchf = new WatchFunction();
            engine.declareFunction(watchf);
            funcs.add(watchf);
            IsNilFunction inf = new IsNilFunction();
            engine.declareFunction(inf);
            funcs.add(inf);
            IsNotNilFunction innf = new IsNotNilFunction();
            engine.declareFunction(innf);
            funcs.add(innf);
            loadClipsFunctions(engine);
        } catch (FunctionException e) {
            engine.writeMessage(e.getMessage() + System.lineSeparator());
        }
    }

    public List<Function> listFunctions() {
        return funcs;
    }
}
