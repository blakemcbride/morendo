package org.morendo.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.logging.log4j.Logger;
import org.morendo.rete.Rete;
import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.RetractException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.io.Serializable;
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

    /** Passes over what has no setter. */
    private static final ObjectMapper lenient =
            new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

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

    /** A copy of every object; an object that cannot be copied is shared, with a warning. */
    static List<Object> copies(List<Object> data, Logger log) {
        List<Object> out = new ArrayList<>(data.size());
        for (Object o : data) {
            if (o == null) {
                continue;
            }
            try {
                out.add(copy(o));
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

    /**
     * A copy through Jackson: the data came from JSON, so it converts back. A property with no
     * setter does not, a computed one such as a total; it is passed over as long as the copy then
     * has the same value, and is not state the copy lost. (Such a bean was shared, and one
     * request's change showed in the next.) What that does not copy may be serializable.
     */
    private static Object copy(Object o) {
        try {
            return mapper.convertValue(o, o.getClass());
        } catch (IllegalArgumentException e) {
            try {
                Object copy = lenient.convertValue(o, o.getClass());
                if (mapper.valueToTree(o).equals(mapper.valueToTree(copy))) {
                    return copy;
                }
            } catch (IllegalArgumentException again) {
                e.addSuppressed(again);
            }
            if (o instanceof Serializable) {
                try {
                    return serialized(o);
                } catch (IOException | ClassNotFoundException | RuntimeException again) {
                    e.addSuppressed(again);
                }
            }
            throw e;
        }
    }

    private static Object serialized(Object o) throws IOException, ClassNotFoundException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(o);
        }
        ClassLoader loader = o.getClass().getClassLoader();
        try (ObjectInputStream in =
                new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray())) {
                    @Override
                    protected Class<?> resolveClass(ObjectStreamClass type)
                            throws IOException, ClassNotFoundException {
                        try {
                            return Class.forName(type.getName(), false, loader);
                        } catch (ClassNotFoundException e) {
                            return super.resolveClass(type); // a primitive type
                        }
                    }
                }) {
            return in.readObject();
        }
    }
}
