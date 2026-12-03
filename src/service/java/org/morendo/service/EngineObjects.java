package org.morendo.service;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.logging.log4j.Logger;
import org.morendo.rete.Rete;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.RetractException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The initial-data objects each engine was given. Every engine gets its own copies: one set of
 * beans asserted into every pooled engine made a setter called in one request modify the facts of
 * all the engines, from the wrong thread, and kept closed engines registered as listeners.
 */
final class EngineObjects {

    private static final ObjectMapper mapper = new ObjectMapper();

    private final Map<Rete, List<Object>> byEngine =
            Collections.synchronizedMap(new IdentityHashMap<>());

    /** Asserts copies of the data into the engine and remembers them; false if that fails. */
    boolean assertCopies(Rete engine, List<Object> data, Logger log) {
        List<Object> objects = copies(data, log);
        try {
            engine.assertObjects(objects);
        } catch (AssertException e) {
            log.info(e.toString(), e);
            return false;
        }
        if (this.byEngine.put(engine, objects) == null) {
            engine.addCloseHook(() -> this.byEngine.remove(engine));
        }
        return true;
    }

    /** Retracts the objects the engine was given, then asserts fresh copies. */
    boolean reassert(Rete engine, List<Object> data, Logger log) {
        List<Object> old = this.byEngine.get(engine);
        if (old != null) {
            for (Object o : old) {
                try {
                    engine.retractObject(o);
                } catch (RetractException e) {
                    log.info(e.toString(), e);
                    return false;
                }
            }
        }
        return assertCopies(engine, data, log);
    }

    /**
     * A copy of every object through Jackson (the data came from JSON, so it converts back); an
     * object Jackson cannot copy is shared, with a warning.
     */
    static List<Object> copies(List<Object> data, Logger log) {
        List<Object> out = new ArrayList<>(data.size());
        for (Object o : data) {
            if (o == null) {
                continue;
            }
            try {
                out.add(mapper.convertValue(o, o.getClass()));
            } catch (IllegalArgumentException e) {
                log.warn(
                        "cannot copy a "
                                + o.getClass().getName()
                                + " for each engine; the engines share it: "
                                + e.getMessage());
                out.add(o);
            }
        }
        return out;
    }
}
