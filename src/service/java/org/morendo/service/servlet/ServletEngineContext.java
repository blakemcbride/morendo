/*
 * Copyright 2002-2010 Peter Lin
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

package org.morendo.service.servlet;

import jakarta.servlet.ServletContext;

import org.morendo.rete.Fact;
import org.morendo.rete.Rete;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.RetractException;
import org.morendo.service.EngineContext;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class ServletEngineContext implements EngineContext {

    private RuleStartupService ruleService = null;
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

    private List<Object> objectList = new ArrayList<>();
    private ServletContext servletContext = null;

    protected ServletEngineContext() {}

    public ServletEngineContext(
            RuleStartupService service,
            org.morendo.rete.Rete engine,
            String applicationName,
            String version,
            ServletContext servletContext) {
        this.ruleService = service;
        this.engine = engine;
        this.applicationName = applicationName;
        this.version = version;
        this.servletContext = servletContext;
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
            objectList.add(data);
            engine.assertObject(data, null, isStatic, isShadowed);
        } catch (AssertException e) {
            servletContext.log("ServletEngineContext error asserting Object:", e);
            throw e;
        }
    }

    public void asssertObjects(List<?> data, boolean isStatic, boolean isShadowed)
            throws AssertException {
        objectList.addAll(data);
        Iterator<?> itr = data.iterator();
        while (itr.hasNext()) {
            try {
                assertObject(itr.next(), isStatic, isShadowed);
            } catch (AssertException e) {
                servletContext.log("ServletEngineContext error asserting Object:", e);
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
        Iterator<Object> itr = objectList.iterator();
        while (itr.hasNext()) {
            try {
                this.engine.retractObject(itr.next());
            } catch (Exception e) {
                servletContext.log("Error closing ServletEngineContext", e);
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
            servletContext.log("ServletEngineContext error modifying Object:", e);
            throw e;
        } catch (RetractException e) {
            servletContext.log("ServletEngineContext error modifying Object:", e);
            throw e;
        }
    }

    public void modifyObjects(List<?> data) throws AssertException, RetractException {
        Iterator<?> itr = data.iterator();
        while (itr.hasNext()) {
            try {
                engine.modifyObject(itr.next());
            } catch (AssertException e) {
                servletContext.log("ServletEngineContext error modifying Object:", e);
                throw e;
            } catch (RetractException e) {
                servletContext.log("ServletEngineContext error modifying Object:", e);
                throw e;
            }
        }
    }

    public void removeObject(Object data) throws RetractException {
        try {
            engine.retractObject(data);
        } catch (RetractException e) {
            servletContext.log("ServletEngineContext error removing Object:", e);
            throw e;
        }
    }

    public void removeObjects(List<?> data) throws RetractException {
        Iterator<?> itr = data.iterator();
        while (itr.hasNext()) {
            try {
                engine.retractObject(itr.next());
            } catch (RetractException e) {
                servletContext.log("ServletEngineContext error removing Object:", e);
                throw e;
            }
        }
    }

    public void reset() {
        engine.resetObjects();
    }
}
