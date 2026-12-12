# Using Morendo from Multiple Threads

Each thread gets its own session. A session is an `org.morendo.rete.Rete` engine, and every session
starts from a common base, an `org.morendo.rete.RuleBase`:

1. At start-up, put the common templates, rules, functions and facts into one `RuleBase`.
2. In each thread, call `base.newEngine()`. The new session begins with everything in the base.
3. From then on the session is on its own. It can add, change or remove rules, templates, functions,
   globals and facts. Neither the base nor any other session sees the changes.
4. Call `close()` when the session is finished.

```
                 RuleBase (common rules and facts)
                /            |            \
        newEngine()     newEngine()     newEngine()
             |               |               |
         session A       session B       session C
        + own rules     + own rules     + own rules
        + own facts     + own facts     + own facts
```

**The one rule: only one thread may use a session at a time.** A `Rete` is not thread-safe. A
`RuleBase` is: any number of threads may call `newEngine()` on it at once.

## Example

Three threads start from the same tax rules and rates. The first uses the base as it is, the second
adds a rule of its own, and the third changes a base fact and removes a base rule.

```java
import org.morendo.rete.Rete;
import org.morendo.rete.RuleBase;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class MultipleThreads {

    /** The common base: what every session starts with. */
    static final String BASE = """
            (deftemplate rate  (slot region) (slot pct))
            (deftemplate order (slot id) (slot region) (slot amount))

            (defrule tax
              (order (id ?id) (region ?r) (amount ?a))
              (rate (region ?r) (pct ?p))
            =>
              (printout t "order " ?id " tax " (/ (* ?a ?p) 100) crlf))

            (defrule large-order
              (order (id ?id) (amount ?a&:(> ?a 1000)))
            =>
              (printout t "order " ?id " is large" crlf))

            (deffacts rates
              (rate (region north) (pct 5))
              (rate (region south) (pct 8)))
            (reset)
            """;

    /** Runs any CLIPS, definitions and calls alike, in one session. */
    static void run(Rete session, String clips) {
        if (!session.loadRuleset(
                new ByteArrayInputStream(clips.getBytes(StandardCharsets.UTF_8)))) {
            throw new IllegalArgumentException("not loaded: " + clips);
        }
    }

    /** One thread's work: start from the base, add what is this session's own, fire. */
    static String session(RuleBase base, String own) {
        StringWriter out = new StringWriter();
        Rete session = base.newEngine();
        try {
            session.addPrintWriter("out", out);      // this session's output
            run(session, own);
            session.fire();
            return out.toString();
        } finally {
            session.close();
        }
    }

    public static void main(String[] args) throws Exception {
        RuleBase base = new RuleBase().eval(BASE);   // or .load("rules/base.clp")
        base.newEngine().close();                    // reports an error in the base now

        String order = "(assert (order (id 1) (region north) (amount 2000)))";
        List<String> work = List.of(
                // A: the base as it is
                order,
                // B: a rule of its own
                """
                (defrule north-discount
                  (order (id ?id) (region north))
                =>
                  (printout t "order " ?id " gets the north discount" crlf))
                """ + order,
                // C: another rate for north, and one base rule fewer
                """
                (defrule new-rate
                  (declare (salience 200))
                  ?f <- (rate (region north) (pct 5))
                =>
                  (modify ?f (pct 10)))
                (undefrule large-order)
                """ + order,
                // A again: what B and C did is not seen
                order);

        ExecutorService threads = Executors.newFixedThreadPool(work.size());
        List<Future<String>> results = new ArrayList<>();
        for (String own : work) {
            results.add(threads.submit(() -> session(base, own)));
        }
        for (int i = 0; i < work.size(); i++) {
            System.out.println("--- " + List.of("A", "B", "C", "A again").get(i));
            System.out.print(results.get(i).get());
        }
        threads.shutdown();
    }
}
```

To run it after `./bld build`, save it as `MultipleThreads.java` and use:

```sh
java -cp "target/core/classes:libs/*" MultipleThreads.java
```

Output:

```
--- A
order 1 tax 100.0
order 1 is large
--- B
order 1 tax 100.0
order 1 is large
order 1 gets the north discount
--- C
order 1 tax 200.0
--- A again
order 1 tax 100.0
order 1 is large
```

## Building the base

Steps run in the order you add them, once for each new session.

| Step | Adds |
|---|---|
| `load("rules/base.clp")` | a CLIPS file, URL or `classpath:` resource |
| `load(inputStream)` | CLIPS from a stream |
| `eval("(defrule ...) ...")` | CLIPS text |
| `declareObject(Order.class)` | a Java class as a template; add a name to shorten it |
| `configure(engine -> ...)` | any other Java set-up, such as your own functions |

```java
RuleBase base = new RuleBase()
        .declareObject(Order.class, "Order")     // before the rules that use it
        .configure(engine -> engine.declareFunctionGroup(new PricingFunctions()))
        .load("rules/base.clp");
```

- **Base facts:** write them in `deffacts` and end the base with `(reset)`. `deffacts` alone asserts
  nothing.
- **Errors:** a missing file throws from `load`. CLIPS that doesn't parse, or a rule that can't be
  compiled, throws from `newEngine()`, so call `newEngine()` once at start-up.
- **Files are read once**, when the step is added. The exception is a `(batch ...)` inside the base,
  which reads its file again for every session.
- **Later additions:** a step added later reaches only the sessions created after it.

## Adding to a session

```java
session.build("(defrule ...)");                    // definitions only; false if refused
session.loadRuleset("rules/customer-42.clp");      // a file of definitions and calls
session.loadRuleset(inputStream);                  // from a stream, as run() above; see below
session.assertObject(order, null, false, true);    // a Java object as a fact
session.fire();
```

`build` and `loadRuleset` return `false` when something was refused. The reason goes to the session's
output, so add a print writer first. Neither undoes the part that did load.

The two forms of `loadRuleset` differ in one thing. With a file name an expression that fails
while it runs (an unknown function, a division by zero) is reported like a syntax error and the
rest of the file is loaded. With a stream that error is thrown, and nothing after the expression
runs; only a syntax error is reported and skipped.

## What to watch for

- **Always close a session.** Each one has a background thread, so a session that is dropped without
  `close()` is never garbage collected.
- **Don't share Java objects between sessions.** Facts written in CLIPS are new in every session. An
  object is not: if a `configure` step asserts one, create it inside the step. Otherwise all sessions
  hold the same object, and changing it notifies all of them on the thread that made the change. The
  same goes for your own Java functions, unless they are thread-safe.
- **`(reset)` returns a session to its `deffacts`**, the base's and its own. Other facts go, including
  any the base made with `(assert ...)`. Rules stay.
- **`(clear)` removes everything from that session**, the base's rules included. To start over, close
  the session and call `newEngine()`.
- **A `(fire)` in the base** runs again for every new session.
- **Passing a session to another thread** is fine if the first has stopped using it and the hand-over
  is a safe one, such as an executor, a concurrent queue or a lock.
- **What is shared by the whole JVM:** strategies registered with `(defstrategy ...)`, and the agents
  and content handlers of the messaging module. These registries are thread-safe. Files are shared
  too: two sessions that `(open ...)` the same file for writing overwrite each other.

## Cost

A session is a full copy of the base, not a view of it, so creating one takes time and memory in
proportion to the base. Measured on a 32-thread machine with a warm JVM:

- A base of 500 rules and 1,000 facts gives a new session in about 4 ms.
- Creating such a session, firing 1,000 rules and closing it ran 200 times a second on 1 thread, 1,270
  on 8 and 1,830 on 16.
- 2,000 sessions of a very small base, all open at once, took about 280 MB.

For many short requests with the same rules, the service module's `EnginePool` reuses engines instead
of creating them. See the chapter "Embedding the Engine in Java" in `manual/morendo.pdf`.
