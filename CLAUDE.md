# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

Morendo is a RETE inference engine in Java that speaks the CLIPS rule language (a fork of the
Jamocha/Sumatra engine; the package root was `org.jamocha` until 2.0.0 and is now `org.morendo`). Deliberately unsupported:
ordered facts. Comments in `.clp` files are `;;` (a single `;` is a token in this grammar). Added on top of plain RETE: MOLAP cubes, graph queries, temporal facts/rules,
`only`/`multiple` conditional elements, no-agenda (event-driven) rules, fuzzy bindings, and a
rule cost function. Design notes for these live in `doc/*.pdf|odt` and `classdiagrams/`. The
version is 3.5.0 (`Constants.VERSION`; the original code was 2.0.0-SNAPSHOT, the modernization 2.0.0). Documents at the root: `README.md` (the GitHub page:
origins, what changed from Peter Lin's original, where things are), `README2.md` (the original
README, kept as is), `BUILDING.md`, `USAGE.md`, `MultipleThreads.md` (one session per thread from a
`RuleBase`) and this file. The plans that drove the 2.0.0
modernization and the 3.0.0 language work were working files and are not in the repository.

## Build and run

The build is Blake's `bld` tool: `./bld <task>` (`bld.cmd` on Windows) compiles and runs
`builder/Tasks.java`, which is the whole build definition (`builder/BuildUtils.java` is bld's
generic helper library; do not edit it). Requires JDK 21; the first build downloads the jars listed
in `Tasks.java` from Maven Central into `libs/` (git-ignored). Everything built goes under `target/`.

```sh
./bld build                 # download libs, generate the parser, compile, copy resources
./bld test                  # + compile tests, run every test class through the JUnit console launcher
./bld test woolfel.rete.SimpleJoinTest      # one test class
./bld golden-update [only_1,manners16]      # regenerate golden files (all, or some)
./bld jar | dist | javadoc  # target/morendo-<version>.jar / .zip / javadoc
./bld lint                  # javac -Xlint:all on every module; must stay at 0 warnings (details in target/lint.txt)
./bld format | format-check # google-java-format (AOSP style) over all sources / fail if anything differs
./bld spotbugs              # SpotBugs over the module classes; fails on high-priority findings (target/spotbugs.txt)
./bld clean | realclean     # remove target/ (+ generated parser); + libs/
./bld list-tasks
./morendo -shell            # interactive shell from a checkout (or -gui); needs a prior build
```

Layout: one source root per module, `src/<module>/java` with resources in
`src/<module>/resources`, compiled to `target/<module>/classes` and packaged as
`target/morendo-<module>-<version>.jar`. The modules and what they may depend on (enforced by
compiling each against only its own dependencies, see `MODULES` in `Tasks.java`):

| module | packages | third-party |
|---|---|---|
| `core` | `rete`, `rule`, `parser`, `model`, `mapping`, `messagerouter`, `nn`, `fuzzy` | Log4j only |
| `examples` | `woolfel.examples.*` beans and the `org.morendo.sample.im` example | - |
| `messaging` | `messaging`, `messaging.functions`, `messaging.agent` | Jakarta JMS |
| `gui` | `gui`, `gui.visualisation`, `gui.functions` (Swing) | - |
| `service` | `service`, `service.servlet` | Jackson, Jakarta Servlet |
| `shell` | `org.morendo.Morendo`, `shell.Shell` (depends on `gui`) | JLine |

`src/core/javacc/clips.jj` is the grammar; tests are in `src/test/java` (goldens and scenario
scripts in `src/test/resources`) and compile against every module. The version is
`Constants.VERSION`; `Tasks.java` reads it for jar and zip names by parsing the source, so keep it
a string literal. Do not use `VERSION` directly from other classes: it is a compile-time constant
and javac inlines it, and since bld recompiles only changed sources the copy goes stale until a
clean build (the shell banner showed 2.0.0 for that reason). Print `Constants.SHELL_MESSAGE` or
call `Constants.version()`, which are read at run time.

bld runs one task per invocation (`./bld clean test` only cleans). It compiles only sources newer
than their class files, so after changing a method or field signature run `./bld clean` and then
`./bld test` to avoid stale-class errors. `./bld lint` compiles everything
(generated parser included) but reports only hand-written sources; the code base is at zero
warnings, so a change that introduces one should fix it rather than suppress it. The remaining
`@SuppressWarnings("unchecked")` mark genuine unchecked casts (mostly `Object`-typed memories). A failed task exits non-zero
(the `guard` wrapper in `Tasks.java`; bld itself would exit 0). `run` and `test` spawn the JVM
without a console, so the interactive shell must be started with `./morendo`, not `bld run`.

Formatting is google-java-format 1.36.1 in AOSP style (4-space indent), enforced by
`./bld format-check`; run `./bld format` before committing rather than formatting by hand.
`./bld spotbugs` runs SpotBugs 4.10.4 over every module except `examples`; the filter
`spotbugs-exclude.xml` skips the generated parser, the deliberate deep-copy `clone()` methods and
the `gc` function, and each exclusion says why. High-priority findings fail the task (CI), medium
and low ones are a backlog listed in `target/spotbugs.txt`. `Rete` is `@NullMarked` (jspecify):
its `find*`/`get*`/`remove*` lookups that answer null for an unknown name and its optional
template, parent and expiration arguments are `@Nullable`; nothing else on it is.

CI (`.github/workflows/ci.yml`) runs `./bld format-check`, `./bld test` and `./bld spotbugs` on
JDK 21. Tests are JUnit 6 (Jupiter),
discovered by scanning `target/test-classes`: a class is a test when it has `@Test` methods
**and** its name matches the launcher's default filter (`*Test`, `*Tests` or `Test*`), so name
new test classes that way. The rest of `src/test` (`*Benchmark*`, `rulebenchmark`, `hashtest`,
`cube`, `sample`) are benchmarks, generators and examples with no `@Test` methods. Engine tests
live in `src/test/java/woolfel/rete`; `src/test/java/woolfel/examples/model` has the bean classes
(`Account`, `Hobby`, ...) that samples and tests assert as facts. File paths in tests and `.clp`
files are relative to the repo root. The two JMS sample tests are `@Disabled` with the reason
(the messaging sample's rule file is not in the repository).

### Golden (characterization) tests

`org.morendo.golden.GoldenSampleTest` runs every self-contained sample under `samples/` plus the
scenario scripts in `src/test/resources/scenarios/` (Manners 16 guests, MOLAP, graph query, and
the language scenarios `slot_calls`, `loops`, `deffunction`, `halt`, `deffacts`, `fact_access`,
`agenda`, `strings`, `routers`, `types`, `lists`, `or_ce`, `forall`, `not_and`, `return_value`) with
`(watch rules)` on, and compares the printed output, the firing trace and template/rule/fact/node
counts with `src/test/resources/golden/<name>.txt`. This is the safety net for engine changes:
any engine change must keep it green, or the golden diff must be reviewed
and regenerated on purpose with `./bld golden-update`. Dates and activation timestamps are masked,
so the files are stable across runs and platforms.

Shell usage (run from the repo root):

```sh
./morendo -shell
Morendo> (batch samples/only/only_1.clp)
Morendo> (facts)
Morendo> (fire)          # NOT (run); the function is named "fire"
Morendo> (exit)
```

Logging is Log4j 2, configured by `src/core/resources/log4j2.xml`: WARN and above to stderr,
`-Dmorendo.log.level=DEBUG` for more, `-Dlog4j2.configurationFile=classpath:log4j2-file.xml` to
also write `logs/morendo.log`. Loggers are obtained with `LogManager.getLogger(X.class)`;
there is no logging wrapper any more. `logs/`, `cache/`, `libs/` and `target/` are git-ignored.

### Parser generation

The CLIPS grammar is `src/core/javacc/clips.jj`. `./bld build` (via the `parser` task) runs
JavaCC 7.0.13 from `libs/tools/` and writes `CLIPSParser*.java`, `Token*.java`,
`ParseException.java`, `SimpleCharStream.java` into `src/core/java/org/morendo/parser/clips/`,
where that directory's `.gitignore` hides them. Never hand-edit generated files; edit `clips.jj`
and rebuild (JavaCC regenerates only when the grammar is newer; `./bld clean` removes them).
`ParserUtils.java`, `OrExpansion.java` and `RuleText.java` (the layout `ppdefrule` prints a rule's
conditions and actions in, from its tokens) in the same package are hand-written (the directory's
`.gitignore` lists the generated files by name). `src/core/javacc/clips-experimental.jj`
is an unused variant of the grammar.

### User manual

`manual/` is the LaTeX user manual and tutorial (`manual/morendo.tex`, one file per chapter under
`manual/chapters/`, U.S. Letter). `make` in that directory builds `manual/morendo.pdf` with
`pdflatex` (three passes); `make clean` removes the auxiliary files. Every shell transcript in it is
real output: `python3 manual/replay.py` replays them all against the build and prints the
differences (timestamps, profiling times and the banner are masked and the `(readline t)` block
is skipped, so it should report 0 differing), and `--rewrite <chapter.tex>`
re-records a chapter's outputs. The tutorial is one continuous session, so its fact ids carry over
between sections; Appendix C lists the remaining limitations.

## Architecture

### Everything is a Function

`org.morendo.rete.Rete` is the engine facade; it delegates to `TemplateRegistry` (declared classes
and templates), `FunctionRegistry` (functions, function groups, measures; also loads any
`FunctionGroup` listed in `META-INF/services/org.morendo.rete.FunctionGroup`, which is how the
`gui` module contributes `view` and the `messaging` module its messaging and agent functions) and
`EngineOutput`
(print writers and the message router). A `Rete` instance is not thread-safe: drive it from one
thread, or through the `MessageRouter` command thread as the shell and GUI do. Serving many
threads means one engine per thread or a pool (the service module's `EnginePool`);
`rete/RuleBase` records a base set (CLIPS read into memory, `declareObject`, `Consumer<Rete>`
steps) and `newEngine()` replays it into a fresh, independent engine, from any thread. With
`RuleBase.deriveTemplates()` a base needs no `deftemplate`: `rete/TemplateUsage` reads the CLIPS
steps in a scratch engine (running only what parsing depends on: templates, modules, globals,
functions, classes), collects every fact name and the slots mentioned for it, and each new engine
starts with a template for the names nothing defines (`derivedTemplates()` is that text, made once
per list of steps); `(derive-templates file+)` does the same in the shell. `Rete.assertFact(String,
Map)`, `modifyFact(Fact, Map)`, `getFactValues(String)` and `getSlotNames(String)` take and give
facts as JDK maps, for a caller that links to nothing else (Kiss, by reflection). The only
JVM-wide state shared between engines is the `Strategies` registry and, in the messaging module,
the content-handler and agent registries, all three thread-safe. Profiling counters are per engine
(`Rete.getProfileStats()`, a `ProfileStats` instance; nothing static is left). A module's
working directory (generated macro classes) is created lazily under `-Dmorendo.workdir`, default
the JVM temp directory, so an engine writes nothing to the current directory. `Rete.close()`
marks the engine closed, stops the router and runs registered close hooks; `(exit)` only
closes the engine (nothing calls `System.exit` except the GUI window). All shell/CLIPS-level
operations (`batch`, `build`, `eval`, `deftemplate`, `defrule`, `fire`, `assert`, ...) are
`Function` implementations:

- `Function`: `getName()`, `executeFunction(Rete, Parameter[])` returning a `ReturnVector`
  (`DefaultReturnVector` of `DefaultReturnValue` tagged with a `ValueType`), `getReturnType()`
  (a `ValueType`), `getParameter()`, `toPPString()`. Comparison operators are the `Operator`
  enum; both replaced int codes in `Constants`.
- Functions are bundled in `FunctionGroup`s (`functions/list/ListFunctions`, `functions/math/MathFunctions`,
  ...). Each group's `loadFunctions(engine)` calls `engine.declareFunction(f)` and records the
  function in the group's list, which is what `(list-deffunctions)` prints. All built-in groups
  are registered in `FunctionRegistry.loadBuiltIns()` (called from `Rete.loadBuiltInFunctions()`);
  the groups added in 3.0.0 are `functions/control` and `functions/type`. To add a built-in: write
  the class, add it to the right group's `loadFunctions`.
- Parameters arrive as `ValueParam` (literal), `BoundParam` (call `resolveBinding(engine)` first),
  `FunctionParam2` (nested call), `SlotParam`, etc. Read arguments with
  `params[i].getValue(engine, ValueType.OBJECT)`, never the engine-less `getValue()`: only the
  former resolves bindings and nested calls. `Parameter`/`ReturnValue`, `Condition` and
  `Constraint` are sealed hierarchies with final leaves, so a new parameter kind or conditional
  element is an explicit change to the closed set.
- Control flow lives in `functions/control`: `progn`, `while`, `loop-for-count`, `foreach`,
  `progn$`, `break`, `return`, `halt`. Loop bodies are `FunctionParam2` arguments evaluated on
  every turn; `break`/`return` throw the stackless `ControlFlow` exception, caught by the loops,
  by `InterpretedFunction` (deffunction bodies) and by the two activation classes (a `return`
  ends the rule's remaining actions). The loop specification `(?i 1 10)` / `(?x <list>)` is
  parsed by `valueParams` as a `FunctionParam2` named `bind` whose first parameter is the
  variable name. `-Dmorendo.loop.limit=<n>` caps the turns of any loop. A `break` that no loop encloses is
  refused when the deffunction or rule is defined (`control/BreakCheck`, called by
  `DeffunctionFunction` and `TemplateValidation`); one built at run time with `eval` is an error
  when it runs. `control/VariableCheck` refuses, at the same two places, a variable that is read but
  that no parameter, pattern, `bind` or enclosing loop gives a value, and a `bind` of a loop's
  variable inside the loop.
  `eval` and `batch` nest at most `Rete.SOURCE_LIMIT` deep (`-Dmorendo.source.limit=<n>`, default
  500; `Rete.enterSource`/`leaveSource`), so source that evaluates or loads itself ends in an error.
- A slot value in `assert`/`modify`/`duplicate` may be a `FunctionParam2`, evaluated by
  `Deftemplate.createFact` and `Deffact.updateSlots`/`cloneFact` (`Deffact.callValue` adapts a
  list result to a multislot). A deffunction body is a list of expressions run by
  `InterpretedFunction`; a bare value in the body is wrapped in `progn` by the grammar. Variable
  tokens allow `-` and `_` after the first character (`?e-index`). A nested call to an unknown
  function throws (`FunctionParam2.require`); a top-level one still answers `false`.

Even `Rete.loadRuleset()` and `Rete.build()` just invoke `BatchFunction` / `BuildFunction`.
`ClipsSource.execute` runs one parsed expression for `batch`, `build`, `RuleBase` and the service's
rulesets and answers false when a construct was not defined; `ClipsSource.load` throws then. A new
function that defines or loads something and answers FALSE on failure goes into its `DEFINING` set.

What a function keeps open outside the engine (a JMS connection) is registered with
`Rete.addResource` and closed by `(clear)`, by `close()` and after a pooled engine's request.
Reading a variable that has no value is an error (`BoundParam`, `DefaultWM.boundValue`); `(bind ?x)`
takes the value away (`Scope.unbind`).

### Input path

Text -> `CLIPSParser` (JavaCC) -> builds `Defrule`/`Defquery`/`GraphQuery`/`Deftemplate`/`Defcube` objects
or `Function` + `Parameter[]` calls -> executed against `Rete`. The shell (`shell/Shell`, JLine
line editing on a terminal and plain reading of piped input, collects input until the parentheses balance) does not call the parser directly: it
sends each expression through a `StringChannel` on `messagerouter/MessageRouter`, whose daemon
command thread takes it from a blocking queue, hands it to `CLIPSInterpreter`, and posts
`MessageEvent`s (COMMAND, ENGINE output, RESULT or ERROR) that the channel reads back. The
shell uses `StringChannel.executeCommand(text, sink)`, which hands each event to the sink as it
arrives; while a channel streams, the router holds the command thread whenever
`MessageRouter.STREAM_LIMIT` events are waiting for it, so a runaway loop's output stays bounded
(the `true` variant still collects a command's events for `fillEventList`).
`MessageRouter.execute(Runnable)` runs Java code on the command thread between two commands; the GUI
reads the engine that way. The
shell returns when the input ends or the engine is closed. `service/` wraps the same engine
for embedding (`RuleService` -> `RuleApplication` -> `EngineContext`, JSON config in
`samples/configuration`, plus a `servlet/` variant). Each application has an `EnginePool`
(`LinkedBlockingDeque`): `getEngine` checks out an idle engine, grows the pool up to `maxPool`,
else waits `checkoutTimeout` ms; `EngineContext.close()`, unless `keepFacts()` was called, restores the engine
(`CheckedOutEngine`, for both kinds of context): it retracts the facts the request added (those
above the fact-id mark taken at check-out) with no rule firing (`Rete.withoutFiring`), reloads the
initial data if the request retracted or modified any of it, resets the defglobals, puts the agenda
and focus of the check-out back (`rete/AgendaSnapshot`, which finds the matches again by their
facts' positions), then checks the engine in. Top-level variables, the strategy, what is watched, the
files and other resources the request opened go back too. An engine whose definitions changed, or that can't be
restored, is closed and replaced. Each engine gets its own copies of the initial-data beans (`EngineObjects`), and an application has one
class loader shared by its engines. An administration reload (`EnginePool.renew`) builds new engines
and retires the old ones, the checked-out ones when they come back;
`RuleApplication.withNewClasses` gives that load a fresh class loader. An application loads whole or
not at all: a rule that does not compile or a missing model class leaves it without engines.

### Rule compilation (rule -> RETE nodes)

`rete/DefaultRuleCompiler.addRule(Rule)`:

1. `rule.resolveTemplates(engine)`, compute `Complexity`, validate (`rule/TemplateValidation`: the
   templates, slots, and the functions called at any depth). A refused rule is printed and sent to the
   `CompilerListener`s (`DefaultRuleCompiler.reject`). Queries go through the same check and
   `rule/QueryVariables`, which requires their variables to be bound.
2. For each `Condition`, `condition.getCompiler(ruleCompiler).compile(...)` builds the alpha side.
   `rete/compiler/CompilerProvider` is a singleton holding one `ConditionCompiler` per CE type:
   Object, Exist, Temporal, Test, And, CubeQuery, Only, Multiple, Forall. The And compiler is a
   stub: a top-level `and` group is flattened by `getRuleConditions`; an `or` group never reaches
   the compiler because the parser expands it into several rules. Constraints (`LiteralConstraint`,
   `AndLiteralConstraint`, `OrLiteralConstraint`, `BoundConstraint`, `PredicateConstraint`) map to the
   `compileConstraint` overloads producing `AlphaNode`, `AlphaNodeAnd/Or`, `AlphaNodePredConstr`,
   `NumericAlphaNode`, `NoMem*` nodes. Equal alpha nodes are shared between rules (not between queries);
   a node's `hashString` is its identity for sharing, so it must name every column it reads
   (`AlphaNodePredConstr` writes `?x@col` for each variable).
   `CompilerProvider` keeps one set of condition compilers per `Rete` instance (a `WeakHashMap`
   keyed by engine); it used to be a JVM-wide singleton, which broke any second engine in a JVM.
3. `compileJoins` links `BaseJoin` nodes; then a `TerminalNode` is attached and actions compiled;
   the rule is added to its `Module`.

Adding a new conditional element touches: a `Condition` class in `org.morendo.rule`, a `ConditionCompiler`
in `rete/compiler` wired into all three `CompilerProvider.getInstance` overloads (rule, query, graph
query), join node classes in `rete/` *and* their `Query*` twins in `rete/query`, and a production in
`clips.jj`.

### Node hierarchy (`org.morendo.rete`)

- `RootNode` -> `ObjectTypeNode` per template -> alpha nodes (`BaseAlpha`, `BaseAlpha2`) -> `LIANode`
  (left input adapter) -> joins (`BaseJoin`) -> terminal.
- Join families: `HashedEqBNode`/`HashedNotEqBNode` (bound-variable joins), `NotJoin`, `ExistJoin`,
  `OnlyJoin`, `MultipleJoin`, `ZJBetaNode` (no bindings), `TestNode`/`NTestNode`, `PredicateBNode`,
  `CubeQueryBNode`, temporal nodes. `*Frst` = first-join variant (left input is the initial fact);
  `*Neq*`/`NotEq` = not-equal binding variants (recent bug fixes were here, for CEs with several
  not-equal slots).
- Terminal nodes: `TerminalNode2` (default, `LinkedActivation`), `TerminalNode3` (effective/expiration
  dates), `NoAgendaTNode` (fires immediately, no agenda), `MLTerminalNode` (modification logic).
- Only `Fact`, `Template`, the slot classes and the fact implementations are `Serializable`;
  nodes, compilers, rules, functions and the GUI are not.
- Values: a word without quotes is a `Symbol` (record, `toString()` is the word, `Symbol.NIL` is
  nil and an unset slot), a quoted text a `String`. The grammar makes symbols wherever an identifier
  is a value; a parameter asked for `ValueType.STRING` answers a symbol's name, so functions taking
  names or text accept either; `Symbol.toJava` converts at the Java boundary (`new`, `call`,
  `set-member`, bean properties). Facts print symbols bare and strings quoted
  (`ConversionUtils.formatSlot`/`quote`). Pattern matching treats a symbol and the string of its
  text as equal (`Evaluate.key`); `eq`/`neq` do not (`Evaluate.evaluateEq`).
- `Evaluate` compares slot values with pattern-matching switches: strings and booleans by text,
  numbers exactly as longs when both are integral and as doubles otherwise, temporal values by
  epoch millisecond, lists (arrays) field by field, anything else by `equals`.
- Agenda order is deterministic and CLIPS's: `Rete.tick()` numbers every change (each fact
  through `RootNode.assertObject`/`retractObject`, each `addRule`, each `refresh`); `Agenda`
  stamps an activation with the current change and an arrival number, and a fact's
  `getRecency()` is the change that last asserted it (so a `modify` makes it recent though it
  keeps its id). Depth fires the newest change first, then (within a change) the
  earlier-defined rule (`Rule.getOrdinal()`), the more recent facts pattern by pattern, the
  earlier arrival; breadth is the exact reverse. Node memories are `LinkedHashMap`s so replay
  order is stable, and the golden tests depend on both. The Manners files define
  `are_we_done` before `continue`, as the classic CLIPS version does; the old fact-id-sum
  order hid that. A `LIANode` replays its parent's alpha memory into a new successor,
  which is how a rule defined after its facts still matches them.
- An error in a condition's expression never stops propagation: the evaluating nodes go through
  `Rete.matches(expression, onError)`, which records the first error of the change and answers
  `onError` (false; true in a not join), and `Rete.endChange()` throws it when the outermost change
  is complete. Anything that makes several asserts or retracts that belong together (modify, reset,
  `load-facts`, a rule's definition) brackets them with `beginChange()`/`endChange()`; a fired
  rule's actions start a level of their own (`Rete.execute`).
- `DefaultRuleCompiler.attachJoinNode` postpones every alpha-side input of a join (recorded in
  `pendingInputs`) until the terminal node is attached (`attachPendingInputs`), so the facts a
  new rule replays flow through the complete rule; only join-to-join links are made at once.
- A `defquery` runs on the network it was compiled with (`Rete.getDefquery` no longer clones);
  `Defquery.executeQuery` empties that network's join memories and result node first. A parameter
  used in several patterns has one `QueryParameterNode` per pattern (`Defquery.parameterNodes`);
  a predicate relating two patterns compiles to a `QueryFuncJoin`, not an alpha node. Bound
  constraints that are not parameters produce no node at all.
- `exists`, `only` and `multiple` in a `defquery` compile to one deferred join,
  `rete/query/QueryQuantifierJoin` (a `QueryBaseNot`, run by `executeJoin` once the facts are in,
  in definition order with the not joins); as the first condition it has no left input and passes
  the first matching fact as row 0. Query rows follow the rule's (`DefaultQueryCompiler.queryRows`).
  `defgraphquery` refuses them (graph queries run no deferred joins). A `temporal` element in a query
  is a `QueryWindowNode`.
- `(slot ?x&~?y)` parses as an intra-fact chain; `ObjectConditionCompiler.expandCrossPatternBindings`
  turns the entries whose variable another pattern bound into ordinary (negated) bound
  constraints, i.e. join bindings.
- `temporal-activation` rules queue expired temporal facts on `Rete.retractLater`; the engine
  retracts them after the current assertion has propagated (`flushPendingRetracts`).
- `deffacts` are `Deffacts` objects stored on the module (`Module.addDeffacts` and friends), in
  definition order; defining one asserts nothing. `Rete.resetAll()` (the `reset` function)
  retracts every fact including the initial fact, restarts fact numbering when no Java objects
  are asserted, asserts a fresh initial fact, then every deffacts of every module, then re-asserts
  the objects. `resetFacts`/`resetObjects` keep their old retract-and-re-assert meaning.
- A terminal node keeps a fired match in its memory (`LinkedActivation.fired`), so `refresh` can
  re-activate it; the entry goes when the facts are retracted. `TerminalNode2.retractFacts` only
  touches the agenda for unfired activations, and `MLTerminalNode` overrides `removeActivation`
  to drop the entry because its retract path reads "missing" as "already fired".
  `ObjectTypeNode.retractFact` propagates to terminal successors (rules with no LHS).
- `LinkedActivationList` keeps the activations sorted in a tree when the strategy is
  `Strategy.isFixed()` (the built-in ones) and searches the whole list for the next one otherwise; what
  an activation's order depends on must not change while it waits (`Defrule.setSalience` has the
  module's list sorted again).
- `(agenda)` lists activations through `ActivationList.activations()`, which repeats the choice
  `nextActivation` makes on a copy so the order matches firing; `Rete.fire(n)` checks the count
  before taking the next activation (it used to drop one).
- Routers: `EngineOutput` holds the console writers (`addPrintWriter`, which receive everything
  sent to `t`), the file routers of `(open)` (`Rete.openRouter`/`closeRouter`; a message to an
  open name goes there alone; `nil` drops it, and `accepts` reports a name that is not open) and the
  input side (`readLine`; `setInputSupplier` is how the
  shell feeds `(readline t)` from JLine). The old `read` function is now `read-command`.
- Predicate constraints: `PredicateConstraint.isPredicateJoin` is true only when the predicate
  uses a variable of another pattern (globals and nested calls are searched, `?*x*` never counts);
  the operator alpha nodes (`NumericAlphaNode`, ...) are used only for `isSimpleOperator()`, the
  variable against one literal, everything else is an `AlphaNodePredConstr` whose identity for
  node sharing is the text of the call (`hashString`). `bindOwnVariable` points every nested
  occurrence of the slot's variable at row 0 of the fact. A running `Defquery` pushes itself as
  the binding `Scope`, which is how a predicate reads a query parameter.
- Grammar: `nil` is an argument; a word (`IDENTIFIER`) takes CLIPS's characters but does not start
  with `+ * = < >` or a quote; `word()` is any word, reserved ones included (slot, rule, query names,
  values), `name()` one that may name a template or function (`isName`/`isReservedSymbol` are the same
  sets for lookahead, so a new keyword token goes into both);
  `defglobal` has its own production accepting `?*x* = 1` pairs, and `!=`/`<>` and `not` are
  function names in predicates. `?` and `$?` are the wildcard tokens `WILD`/`MWILD`.
- Multifield patterns: `templatePatterns` reads a slot as a sequence of elements; one element is
  kept as the constraint(s) it parsed to, anything else (none, two or more, a wildcard) becomes a
  `MultifieldConstraint` (elements single or multi, each with its constraints).
  `ObjectConditionCompiler.expandMultifields` runs once per pattern: on a `MultiSlot` it gives each
  sequence a base column after the template's slots, sets every element constraint's `column` to
  `base + i` and adds those constraints to the pattern right after their sequence (they are not
  printed); single-field constraints on a multislot, `(items a)`, `(items ?x)`, become a sequence
  of one field as in CLIPS, `(items $?x)` still binds the whole slot. The sequence compiles to a
  `MultifieldNode`, which splits the list every way the pattern allows (earlier sequences shortest
  first) and passes each split on as a `MultifieldFact` (the fact plus the fields at the virtual
  columns; identity equality; its `MultifieldMemory` maps a fact to its splits for the retract).
  After it the element constraints are ordinary literal, bound and predicate constraints on those
  columns (`Constraint.columnOf`, `DefaultRuleCompiler.slotOf/slotAt`), so alpha nodes, local
  variables, bindings and joins all work unchanged. A fact address unwraps with `Fact.base()`
  (`BoundParam.getFact/getValue`, `Defrule.getBindingValue`). Queries
  take a multislot only whole (`rejectMultifields`). An unset multislot is the empty list, and a
  list variable in an asserted or modified multislot is spliced in (`Deffact.cloneFact`,
  `updateSlots`/`spliceValues`).
- `(or ...)`: the parser expands a rule with an or group into one rule per combination
  (`OrExpansion`, rebuilding the text from the tokens kept by `OrCondition`, then re-parsing).
  Members are `name&n` with `Defrule.getOrGroup()` set and the written text in
  `getSourceText()`; `Module.findRules(name)` resolves a written name to its members, and the
  rules functions use it. The grammar must keep the token chain intact for this (no
  `exp.next = null`).
- `(forall A B+)`: `ForallCondition` compiles (`ForallConditionCompiler`) to a sub-network, the
  outer tuples joined with A and the Bs, and two `TupleNotJoin`s, a not-join whose right input is
  tuples (through `RightInputAdapter`) matched by prefix; the outer one emits the entering tuples
  unchanged. While a fact propagates a `TupleNotJoin` only counts; `RootNode.settle` has each one
  pass on or take back its tuples once the fact has been everywhere, in node-id order, so a fact
  that feeds both sides does not make the match go false and true again (node ids must rise along
  the network for that). Inner patterns take the rows after the outer tuple, so their variables are local.
- `(not (and CE+))`: `NotAndCondition` compiles (`NotAndConditionCompiler`) to a forall-style
  sub-network: the entering tuples joined with the group's elements in order (patterns, negated
  patterns, tests, nested groups) and one `TupleNotJoin` (labelled not/and) that blocks every
  entering tuple some complete chain extends. Positive patterns take the rows after the entering
  tuple. The group's own variables are local: `compile` takes their bindings off the rule
  (`Rule.removeBinding`) and `build` puts them back only while the group's joins are made. Every
  `(not (and (` parses as a group (a call among its elements is a `TestCondition`); other CEs
  inside it are a parse error. In a `defquery` the same construction ends in a deferred
  `rete/query/QueryTupleNotJoin`, whose `Input` counts the group's tuples per entering tuple; the
  group's own not joins are registered before it, so `notJoins` runs them in the right order. A
  query that opens with a negated pattern or a group starts from the initial fact
  (`DefaultQueryCompiler.positiveFirst`), which `QueryResultNode` leaves out of the rows.
- `Defmodule.removeRule` also detaches the rule's terminal node, which is what stops a rule whose
  tuples come from the initial fact or a sub-network, and takes the rule's activations off the
  agenda.
- A test element's parameters get the tuple's facts from `TestNode`/`NTestNode.setParameters`,
  which hand them down to nested calls (`FunctionParam2.setFacts`); `FunctionParam2.configure`
  gives the variables of calls at every depth their row and column.
- A rule that opens with `(not ...)` and has more conditions starts from the initial fact
  (`DefaultRuleCompiler.startsWithInitialFact`): row 0 is the initial fact and the negated
  pattern is a `NotJoin` with no bindings. It used to be compiled as a positive pattern.
- `(slot =(expr))` is a `PredicateConstraint` on a generated variable `_rvN` calling `eq`; in a
  join it is a `Binding2` with a function, whose parameters are re-bound per evaluation
  (`Binding2.getParameters` now copies a nested call's parameters).
- Modules: `DefaultWM.addModule` does not change the focus (`defmodule` does, via
  `Rete.addModule(name, true)`); `auto-focus` rules push their module with `pushFocus`, and
  `fire()` pops back when that module's agenda is empty. `TemplateRegistry.findTemplate` accepts
  `MODULE::name` and searches the focus module, `MAIN`, then every module.
- Node memories are NOT stored in nodes. `WorkingMemory` (`DefaultWM`) owns them via the generic
  `getAlphaMemory / getBetaLeftMemory / getBetaRightMemory` (`<T> T`, keyed by node; the node that
  created a memory knows its type), plus facts, deffacts, defglobals, modules, cubes, and the
  `Agenda`. `Rete.newMap()` and friends are generic factories for those maps.
- `JoinMemory` is the left memory of `HashedEqBNode`, `HashedEqNJoin`, `HashedNotEqBNode`,
  `HashedNotEqNJoin`, `NotJoin`, `PredicateBNode` and `QuantifierJoin`, and the right memory of the
  last three: a map in order of arrival whose
  `matching(index)` gives the entries with the same values of the join's equality bindings
  (`BaseJoin.leftKey`/`rightKey`; a key without values matches every entry). An entry stays under the
  values it came with; the join's other tests are evaluated on the entries found.
- `rete/query` mirrors the node set (`QueryRootNode`, `QueryObjTypeNode`, `QueryHashedEqJoin`, ...) for
  `defquery` / graph queries; `DefaultQueryCompiler` and `GraphQueryCompiler` reuse the same condition
  compilers through their `Query` overloads.

### Facts, templates, Java objects

- `Deftemplate` = unordered fact with `Slot`s; `Deffact` is a fact instance. Templates and rules live
  in CLIPS-style `Module`s (default `MAIN`, `Constants.MAIN_MODULE`).
- Java beans are used directly: `Rete.declareObject(Class)` introspects with `Defclass` and creates a
  template named after the class, so rules match `(woolfel.examples.model.Account (age ?a))`.
  Objects are asserted as shadow facts; `rete/macro` (`ReadMacro`/`WriteMacro`) is the optional
  non-reflective property access path.
- `TemporalFact`/`TemporalDeffact` carry effective/expiration times as epoch milliseconds; the
  public API (`Rete.assertTemporalObject`, `assertFact(TemporalFact, Instant, Instant)`) and the
  time functions (`now`, `eq-day`, `within-seconds`, `add-hours`, ...) use `java.time.Instant`.
  DATE slot values are Instants; `Evaluate` also accepts `java.util.Date`/`Calendar` from beans,
  and time strings are ISO-8601. `model/Graph|Node|Edge` are
  auto-declared for graph queries; `Cube`/`Defcube`/`Defdimension`/`Defmeasure` + `rete/measures`
  implement MOLAP. A cube is filled by a generated no-agenda rule; a new definition replaces the old
  one (`Rete.undefineCube`) unless a rule or query reads the cube. A shadow fact copies array
  properties and holds other objects by reference.

### Agenda and firing

`Agenda` holds activations per `Module`; ordering is a `Strategy` (`rete/strategies`: depth, breadth,
recency). `Rete.fire()` / `fire(n)` drains the focused module; `(halt)` sets `Rete.halted`, which
`fire()` clears on entry and checks after every activation, leaving the agenda intact. Rule properties (`salience`,
`auto-focus`, `no-agenda`, `remember-alpha`, `hashed-memory`, `temporal-activation`, `effective-date`,
`expiration-date`, `rule-version`, `chaining-direction`) are
parsed into `Rule` setters in `clips.jj` (`ruleBody()`).

### Other packages

`rete/fuzzy` is the FuzzyJ-inspired
`FuzzyBinding`; `gui/visualisation` and `gui/` are the Swing network viewer and GUI tabs;
`messaging/` is a Jakarta Messaging (JMS) client; `service/servlet` targets Jakarta Servlet;
`rete/util/IOUtilities.open` is the one place that turns a location string (URL, `classpath:`
resource or file path) into a stream; `rule/util/TopologyCostCalculation`
is the README's rule cost function, and `rule/util/FactSearch` finds the facts of `generate-facts`
and `test-rule` by trying values from the rule's literals. `benchmark/manners` holds the classic Manners benchmark rule files.
