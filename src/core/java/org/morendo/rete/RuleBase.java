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
package org.morendo.rete;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.morendo.parser.clips.CLIPSParser;
import org.morendo.rete.util.IOUtilities;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A base set of templates, rules, functions and facts that any number of engines start from. The
 * steps are recorded once, CLIPS sources read into memory, and {@link #newEngine()} replays them
 * into a fresh engine, which from then on is independent of the base and of every other engine.
 *
 * <p>A rule base is safe to share between threads: each step added replaces the recorded list with
 * a new one, so {@code newEngine()} may be called from many threads at once, each building its own
 * engine. A Java object asserted by a {@link #configure} step is the same object in every engine
 * unless the step creates it, so base facts are best written in CLIPS.
 */
@NullMarked
public final class RuleBase {

    /**
     * A recorded step; a CLIPS one keeps its source, for {@link #deriveTemplates}.
     *
     * @param setup a {@link #configure} step, which runs in the new engines only
     */
    private record Step(
            Consumer<Rete> action, byte @Nullable [] clips, String origin, boolean setup) {}

    /**
     * The templates derived for a list of steps: CLIPS text, empty when none is needed, and the
     * same text divided over the steps, each template with the CLIPS step that first uses its name.
     */
    private record Derived(List<Step> steps, String templates, List<String> perStep) {}

    private volatile List<Step> steps = List.of();

    /** The extra slots of derived templates; null while templates are not derived. */
    private volatile String @Nullable [] derive = null;

    private volatile @Nullable Derived derived = null;

    /**
     * Records the CLIPS source at a location (a file path, URL or {@code classpath:} resource),
     * read now and kept in memory.
     *
     * @throws UncheckedIOException if the location cannot be read
     */
    public RuleBase load(String location) {
        try (InputStream in = IOUtilities.open(location)) {
            return addClips(in.readAllBytes(), location);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + location, e);
        }
    }

    /**
     * Records the CLIPS source read from a stream, which the caller closes.
     *
     * @throws UncheckedIOException if the stream cannot be read
     */
    public RuleBase load(InputStream in) {
        try {
            return addClips(in.readAllBytes(), "stream");
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read the rule base stream", e);
        }
    }

    /** Records CLIPS text, any number of constructs and calls. */
    public RuleBase eval(String clips) {
        return addClips(clips.getBytes(StandardCharsets.UTF_8), "text");
    }

    /** Records the declaration of a Java class as a template named after the class. */
    public RuleBase declareObject(Class<?> type) {
        return add(engine -> engine.declareObject(type));
    }

    /** Records the declaration of a Java class as a template of the given name. */
    public RuleBase declareObject(Class<?> type, @Nullable String templateName) {
        return add(engine -> engine.declareObject(type, templateName));
    }

    /**
     * Records any other setup, such as declaring Java functions or function groups. The step runs
     * once for every new engine, on the thread that calls {@link #newEngine()}, and nowhere else.
     */
    public RuleBase configure(Consumer<Rete> step) {
        return add(new Step(step, null, "", true));
    }

    /**
     * A rule base that starts with this one's steps, and derives templates if this one does. Steps
     * added to either afterwards are not seen by the other, so a common base can be extended for
     * one use, with rules of its own, and left as it is for the rest.
     */
    public synchronized RuleBase copy() {
        RuleBase copy = new RuleBase();
        copy.steps = this.steps;
        copy.derive = this.derive == null ? null : this.derive.clone();
        return copy;
    }

    /**
     * Has every new engine start with a template for each fact name the base's CLIPS sources use
     * and nothing defines, so that a rule base needs no {@code deftemplate}. Such a template has a
     * single-field slot for every slot the sources mention for that name, in any of them: in
     * patterns, in the facts of {@code assert} and {@code deffacts}, in {@code modify} and {@code
     * duplicate} of a fact a pattern of the same rule bound, in queries and in functions. A
     * template the base defines, with {@code deftemplate} or as a Java class, is used as written;
     * one is needed for a multislot, a type or a default.
     *
     * <p>A derived template is defined just before the first CLIPS step that uses its name, unless
     * the engine has a template of that name by then, one a {@link #configure} step declared for
     * instance.
     *
     * <p>The sources are looked through once, at the first {@link #newEngine()} after the last step
     * was added. Without this call a name with no template is an error, as it always was; with it a
     * misspelled fact name is not noticed.
     *
     * @param extraSlots slots every derived template gets besides those the sources mention
     * @throws IllegalArgumentException for a name that is not one word
     */
    public synchronized RuleBase deriveTemplates(String... extraSlots) {
        for (String slot : extraSlots) {
            // found only by the first new engine, as a parse error in "derived templates"
            if (slot == null || !slot.matches("[^\\s()\"?;]+")) {
                throw new IllegalArgumentException("not a slot name: \"" + slot + "\"");
            }
        }
        this.derive = extraSlots.clone();
        this.derived = null;
        return this;
    }

    /**
     * The templates {@link #deriveTemplates} makes, as CLIPS text; empty when it was not called or
     * the base defines every template it uses. A {@link #configure} step is not run for this, so a
     * template it declares is listed, and left out in the engines.
     *
     * @throws RuntimeException as {@link #newEngine()}, for CLIPS that does not parse
     */
    public String derivedTemplates() {
        Derived made = derived();
        return made == null ? "" : made.templates();
    }

    private @Nullable Derived derived() {
        String[] extra = this.derive;
        List<Step> recorded = this.steps;
        if (extra == null) {
            return null;
        }
        Derived made = this.derived;
        if (made == null || made.steps() != recorded) {
            made = derive(recorded, extra);
            this.derived = made;
        }
        return made;
    }

    /**
     * Looks through the CLIPS steps in a scratch engine, where the classes of the declareObject
     * steps are declared too. A configure step is not run: it is the caller's code, promised to run
     * once for each new engine (it ran here as well).
     */
    private static Derived derive(List<Step> recorded, String[] extra) {
        TemplateUsage usage = new TemplateUsage();
        Rete scratch = new Rete();
        try {
            // the step that first uses each fact name
            java.util.Map<String, Integer> first = new java.util.HashMap<>();
            for (int idx = 0; idx < recorded.size(); idx++) {
                Step step = recorded.get(idx);
                if (step.clips() != null) {
                    usage.scan(scratch, step.clips(), step.origin());
                    for (String name : usage.names()) {
                        first.putIfAbsent(name, idx);
                    }
                } else if (!step.setup()) {
                    step.action().accept(scratch);
                }
            }
            String templates = usage.deftemplates(scratch, extra);
            String[] perStep = new String[recorded.size()];
            java.util.Arrays.fill(perStep, "");
            for (String line : templates.split("\n")) {
                if (!line.isEmpty()) {
                    perStep[first.getOrDefault(Rete.templateName(line), 0)] += line + "\n";
                }
            }
            return new Derived(recorded, templates, List.of(perStep));
        } finally {
            scratch.close();
        }
    }

    /**
     * Creates an engine and replays every recorded step into it, in the order they were added.
     *
     * @throws RuntimeException the first step's failure (a {@link IllegalArgumentException} for
     *     CLIPS that does not parse, or a rule that does not compile); the half-built engine is
     *     closed
     */
    public Rete newEngine() {
        Derived made = derived();
        // the steps the templates were derived for
        List<Step> recorded = made == null ? steps : made.steps();
        Rete engine = new Rete();
        try {
            for (int idx = 0; idx < recorded.size(); idx++) {
                if (made != null) {
                    // kept by the engine, which defines them again after a (clear) in a step
                    engine.defineDerivedTemplates(made.perStep().get(idx));
                }
                recorded.get(idx).action().accept(engine);
            }
        } catch (RuntimeException | Error e) {
            // an Error (TokenMgrError from bad CLIPS, ...) closes the engine too; it leaked
            engine.close();
            throw e;
        }
        return engine;
    }

    private RuleBase add(Consumer<Rete> step) {
        return add(new Step(step, null, "", false));
    }

    private RuleBase addClips(byte[] source, String origin) {
        return add(new Step(clips(source, origin), source, origin, false));
    }

    private synchronized RuleBase add(Step step) {
        List<Step> next = new ArrayList<>(steps);
        next.add(step);
        steps = List.copyOf(next);
        return this;
    }

    /**
     * A step that parses and runs CLIPS source as {@code batch} does, except that an error, or a
     * rule or other construct that cannot be defined, throws instead of being printed.
     */
    private static Consumer<Rete> clips(byte[] source, String origin) {
        return engine ->
                ClipsSource.load(
                        engine, new CLIPSParser(engine, new ByteArrayInputStream(source)), origin);
    }
}
