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
package org.morendo.service;

import org.morendo.rete.Rete;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * The engines of one rule application. Engines are checked out by request threads and checked in
 * when the request is done; the pool grows on demand up to the application's maximum, and a
 * check-out on an exhausted pool waits for an engine to come back. Safe to use from many threads.
 */
public final class EnginePool {

    private final RuleApplication application;
    private final LinkedBlockingDeque<Rete> idle = new LinkedBlockingDeque<>();
    private final Object growth = new Object();
    private int created = 0;

    /** Counts the reloads. */
    private int generation = 0;

    /** The engines this pool made and has not closed; an engine from elsewhere is not taken. */
    private final java.util.Set<Rete> members =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    /** The members to close when they come back: a reload made new engines. */
    private final java.util.Set<Rete> outdated =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    private static final org.apache.logging.log4j.Logger log =
            org.apache.logging.log4j.LogManager.getLogger(EnginePool.class);

    public EnginePool(RuleApplication application) {
        this.application = application;
    }

    public RuleApplication getApplication() {
        return this.application;
    }

    /** Creates the application's initial engines. */
    public void fill() {
        for (int c = 0; c < this.application.getInitialPool(); c++) {
            Rete engine = reserve() ? build() : null;
            if (engine != null) {
                addIdle(engine);
            }
        }
    }

    /**
     * Takes a slot for a new engine, false when there is none. The slot is taken under the lock and
     * the engine built outside it, so other threads' check-outs and timeouts are not held up by a
     * slow initialization.
     */
    private boolean reserve() {
        synchronized (this.growth) {
            if (!hasRoom()) {
                return false;
            }
            this.created++;
            this.application.setCurrentPoolCount(this.created);
            return true;
        }
    }

    /** An engine for the slot taken; null, and the slot free again, when it does not load. */
    private Rete build() {
        int started;
        synchronized (this.growth) {
            started = this.generation;
        }
        Rete engine = load();
        synchronized (this.growth) {
            if (engine != null && started != this.generation) {
                // a reload came in between: it may hold what the files held before
                this.outdated.add(engine);
            }
            if (engine == null) {
                // a half-built engine is not handed out (the result used to be ignored)
                freeSlot();
            } else {
                this.members.add(engine);
            }
        }
        return engine;
    }

    /** A new engine of the application, or null when it does not load. */
    private Rete load() {
        Rete engine = null;
        try {
            engine = new Rete();
            if (this.application.initializeEngine(engine)) {
                return engine;
            }
        } catch (RuntimeException | Error e) {
            // an Error (a StackOverflowError in a rule that fires while loading, a class that
            // does not link) kept the reserved slot
            log.error(e.toString(), e);
        }
        closeQuietly(engine);
        return null;
    }

    /**
     * Replaces the engines by new ones, loaded from the files as they are now. False when they do
     * not load, and the pool keeps the engines it has. An engine that is checked out serves its
     * request to the end and is replaced when it comes back.
     */
    public boolean renew() {
        Rete first = load();
        if (first == null) {
            return false;
        }
        int idleBefore = retire();
        if (reserve()) {
            synchronized (this.growth) {
                this.members.add(first);
            }
            addIdle(first);
        } else {
            closeQuietly(first); // every slot belongs to an engine that is checked out
        }
        for (int count = 1; count < idleBefore && reserve(); count++) {
            Rete engine = build();
            if (engine == null) {
                return false;
            }
            addIdle(engine);
        }
        return true;
    }

    /** Closes the idle engines, and the others when they come back; answers how many were idle. */
    private int retire() {
        synchronized (this.growth) {
            this.generation++;
            this.outdated.addAll(this.members);
        }
        List<Rete> engines = new ArrayList<>();
        this.idle.drainTo(engines);
        for (Rete engine : engines) {
            checkIn(engine);
        }
        return engines.size();
    }

    /** Closes an engine that is being given up; a failing close hook is logged, not thrown. */
    static void closeQuietly(Rete engine) {
        if (engine != null) {
            try {
                engine.close();
            } catch (RuntimeException | Error e) {
                log.warn(e.toString(), e);
            }
        }
    }

    /**
     * An idle engine, a new one while the pool is below its maximum, or one that comes back within
     * the timeout; null when none did. A timeout of zero does not wait.
     */
    public Rete checkOut(long timeoutMillis) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        boolean failed = false;
        while (true) {
            Rete engine = this.idle.pollFirst();
            if (engine == null && !failed && reserve()) {
                engine = build();
                // an application that does not load is tried once, not until the timeout
                failed = engine == null;
            }
            if (engine != null) {
                return engine;
            }
            // until an engine comes back or a slot comes free: one whose engine was closed did not
            // end the wait, and the request timed out with room in the pool
            synchronized (this.growth) {
                while (this.idle.isEmpty() && (failed || !hasRoom())) {
                    long left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                    if (timeoutMillis <= 0 || left <= 0) {
                        return null;
                    }
                    this.growth.wait(left);
                }
            }
        }
    }

    private boolean hasRoom() {
        synchronized (this.growth) {
            return this.created < this.application.getMaxPool();
        }
    }

    private void addIdle(Rete engine) {
        synchronized (this.growth) {
            this.idle.addLast(engine);
            this.growth.notifyAll();
        }
    }

    /** Gives up one slot; the caller holds the lock. */
    private void freeSlot() {
        this.created--;
        this.application.setCurrentPoolCount(this.created);
        this.growth.notifyAll();
    }

    /**
     * Returns an engine to the pool. A closed one is discarded and its slot freed, and so is one
     * that a reload has replaced.
     */
    public void checkIn(Rete engine) {
        boolean member;
        boolean old;
        synchronized (this.growth) {
            member = this.members.contains(engine);
            old = this.outdated.contains(engine);
        }
        if (!member || old) {
            // not a member: made by a pool that has since been replaced (a reinitialize)
            closeQuietly(engine);
        }
        synchronized (this.growth) {
            if (!engine.isClosed()) {
                addIdle(engine);
            } else if (this.members.remove(engine)) {
                // closed by its request, (exit), or because it could not be restored: the next
                // check-out makes a new one (the closed engine was handed out again, empty)
                this.outdated.remove(engine);
                freeSlot();
            }
        }
    }

    /** The engines waiting in the pool. */
    public int idleCount() {
        return this.idle.size();
    }

    /** The engines created so far, checked out or not. */
    public int createdCount() {
        synchronized (this.growth) {
            return this.created;
        }
    }

    /** A copy of the idle engines, for administration views. */
    public List<Rete> snapshot() {
        return new ArrayList<>(this.idle);
    }

    /**
     * Applies an operation to every idle engine, taking them out of the pool while it runs and
     * putting them back after; stops at the first that answers false. Engines checked out at the
     * time are not visited.
     */
    public boolean forEachIdle(Predicate<Rete> operation) {
        List<Rete> engines = new ArrayList<>();
        this.idle.drainTo(engines);
        boolean ok = true;
        try {
            for (Rete engine : engines) {
                if (ok) {
                    ok = operation.test(engine);
                }
            }
        } finally {
            for (Rete engine : engines) {
                addIdle(engine);
            }
        }
        return ok;
    }

    /**
     * Closes the idle engines; one that is checked out keeps its slot and is closed when it comes
     * back (it went on serving requests with the rules and data of before).
     */
    public void closeAll() {
        retire();
    }
}
