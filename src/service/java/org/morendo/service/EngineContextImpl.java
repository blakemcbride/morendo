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

    /** What the engine held at check-out, to restore it for the next request. */
    private CheckedOutEngine checkedOut = null;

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
        this.checkedOut = new CheckedOutEngine(engine);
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
        // the next request gets the engine as the application made it: its initial data
        // afresh (rules may have changed or retracted it, and fired activations would not
        // fire again), the defglobals' own values, and none of this request's facts
        if (!this.keepFacts) {
            this.checkedOut.restoreForPool(
                    this.ruleService.getEnginePool(this.applicationName, this.version));
        }
        this.ruleService.queueEngine(this.applicationName, this.version, this.engine);
        this.engine = null;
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
