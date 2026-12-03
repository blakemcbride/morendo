package org.morendo.service;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.morendo.rete.Fact;
import org.morendo.rete.Rete;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.RetractException;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class EngineContextImpl implements EngineContext {

    private Logger log = LogManager.getLogger(EngineContextImpl.class);
    private RuleServiceImpl ruleService = null;
    private org.morendo.rete.Rete engine = null;
    private String applicationName = null;
    private String version = null;
    private long startTime = 0;
    private long endTime = 0;
    private boolean keepFacts = false;

    /**
     * The facts present at check-out (the initial data), by identity: a request that retracts or
     * modifies one of them changes the initial data.
     */
    private final java.util.Set<Fact> initial =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    /** The highest fact id at check-out; facts above it belong to the request. */
    private long mark = 0;

    private List<?> objectList = new ArrayList<>();

    public EngineContextImpl(
            RuleServiceImpl service, org.morendo.rete.Rete engine, String name, String version) {
        this.ruleService = service;
        this.engine = engine;
        this.applicationName = name;
        this.version = version;
        if (startTime == 0) {
            startTime = System.currentTimeMillis();
        }
        for (Fact fact : engine.getAllFacts()) {
            this.initial.add(fact);
            this.mark = Math.max(this.mark, fact.getFactId());
        }
    }

    public Rete getRuleEngine() {
        return this.engine;
    }

    public void assertObject(Object data, boolean isStatic, boolean isShadowed)
            throws AssertException {
        try {
            if (data instanceof Fact fact) {
                // a fact is asserted as a fact (as an object it matched no template)
                engine.assertFact(fact);
                return;
            }
            engine.assertObject(data, null, isStatic, isShadowed);
        } catch (AssertException e) {
            log.debug(e.toString(), e);
            throw e;
        }
    }

    public void asssertObjects(List<?> data, boolean isStatic, boolean isShadowed)
            throws AssertException {
        Iterator<?> itr = data.iterator();
        while (itr.hasNext()) {
            try {
                assertObject(itr.next(), isStatic, isShadowed);
            } catch (AssertException e) {
                log.debug(e.toString(), e);
                throw e;
            }
        }
    }

    public void close() {
        if (this.engine == null) {
            // closed already: the engine is back in the pool (a second close threw NPE)
            return;
        }
        this.endTime = System.currentTimeMillis();
        long elapsedTime = endTime - startTime;
        // the rules this request fired (getRulesFiredCount counts distinct rules over the
        // engine's whole life)
        this.ruleService.updateStatistics(elapsedTime, this.fired);
        Iterator<?> itr = objectList.iterator();
        while (itr.hasNext()) {
            try {
                this.engine.retractObject(itr.next());
            } catch (Exception e) {
                log.debug(e.toString(), e);
            }
        }
        if (!this.keepFacts) {
            // the next request gets the engine as the application made it: its initial data
            // afresh (rules may have changed or retracted it, and fired activations would not
            // fire again), the defglobals' own values, and none of this request's facts
            org.morendo.service.EngineContextImpl.restore(
                    this.engine,
                    this.ruleService.getEnginePool(this.applicationName, this.version),
                    this.initial,
                    this.mark,
                    this.fired > 0);
        }
        this.ruleService.queueEngine(this.applicationName, this.version, this.engine);
        this.engine = null;
    }

    /**
     * Puts an engine back to the state its application gave it, for the next request: the facts the
     * request added go (those above the fact-id mark); if the request retracted or modified a fact
     * of the initial data, every fact goes and the initial data is asserted again, otherwise the
     * rules' fired matches are put back on the agenda, as a fresh engine has them; and the
     * defglobals take their defglobal values. (Changed initial data, refraction and globals used to
     * carry over to the next request.)
     */
    public static void restore(
            Rete engine,
            EnginePool pool,
            java.util.Set<Fact> initial,
            long mark,
            boolean anyFired) {
        java.util.Set<Fact> remaining =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Fact fact : new ArrayList<>(engine.getAllFacts())) {
            if (fact.getFactId() > mark) {
                try {
                    if (fact.getObjectInstance() != null) {
                        engine.retractObject(fact.getObjectInstance());
                    } else {
                        engine.retractFact(fact);
                    }
                } catch (Exception e) {
                    // a fact a rule already retracted
                }
            } else {
                remaining.add(fact);
            }
        }
        engine.getDefglobalMap().resetValues();
        boolean changed = remaining.size() != initial.size() || !initial.containsAll(remaining);
        if (changed && pool != null) {
            engine.clearFacts();
            engine.clearObjects();
            if (!pool.getApplication().loadInitialData(engine)) {
                LogManager.getLogger(EngineContextImpl.class)
                        .warn("the initial data did not load again into a pooled engine");
            }
        } else if (anyFired) {
            for (org.morendo.rete.Module mod : engine.getWorkingMemory().getModules()) {
                for (Object rule : mod.getAllRules()) {
                    engine.refreshRule((org.morendo.rule.Rule) rule);
                }
            }
        }
    }

    public void keepFacts() {
        this.keepFacts = true;
    }

    public void executeRules() {
        this.fired += engine.fire();
    }

    /** The rules fired through this context. */
    private int fired = 0;

    public String getApplicationName() {
        return this.applicationName;
    }

    public List<?> getObjects() {
        return engine.getObjects();
    }

    public void modifyObject(Object data) throws AssertException, RetractException {
        try {
            engine.modifyObject(data);
        } catch (AssertException e) {
            log.debug(e.toString(), e);
            throw e;
        } catch (RetractException e) {
            log.debug(e.toString(), e);
            throw e;
        }
    }

    public void modifyObjects(List<?> data) throws AssertException, RetractException {
        Iterator<?> itr = data.iterator();
        while (itr.hasNext()) {
            try {
                engine.modifyObject(itr.next());
            } catch (AssertException e) {
                log.debug(e.toString(), e);
                throw e;
            } catch (RetractException e) {
                log.debug(e.toString(), e);
                throw e;
            }
        }
    }

    public void removeObject(Object data) throws RetractException {
        try {
            engine.retractObject(data);
        } catch (RetractException e) {
            log.debug(e.toString(), e);
            throw e;
        }
    }

    public void removeObjects(List<?> data) throws RetractException {
        Iterator<?> itr = data.iterator();
        while (itr.hasNext()) {
            try {
                engine.retractObject(itr.next());
            } catch (RetractException e) {
                log.debug(e.toString(), e);
                throw e;
            }
        }
    }

    public void reset() {
        engine.resetObjects();
    }
}
