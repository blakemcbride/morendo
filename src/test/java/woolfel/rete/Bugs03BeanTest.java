/*
 * Copyright 2002-2008 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://jamocha.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package woolfel.rete;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.morendo.rete.Rete;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;

/** Java objects as facts (Bugs-03 5). */
public class Bugs03BeanTest {

    /** A bean the engine listens to. */
    public static class Bean {

        private final PropertyChangeSupport support = new PropertyChangeSupport(this);
        private int count = 1;

        public int getCount() {
            return this.count;
        }

        public void setCount(int count) {
            int old = this.count;
            this.count = count;
            changed("count", old, count);
        }

        protected void changed(String property, Object old, Object value) {
            this.support.firePropertyChange(property, old, value);
        }

        public void addPropertyChangeListener(PropertyChangeListener listener) {
            this.support.addPropertyChangeListener(listener);
        }

        public void removePropertyChangeListener(PropertyChangeListener listener) {
            this.support.removePropertyChangeListener(listener);
        }

        int listeners() {
            return this.support.getPropertyChangeListeners().length;
        }
    }

    public static class SubBean extends Bean {}

    /** Runs CLIPS text in an engine that has the objects' classes; answers what it prints. */
    static String run(Rete engine, String clips) {
        StringWriter out = new StringWriter();
        engine.addPrintWriter("test", out);
        try {
            engine.loadRuleset(new ByteArrayInputStream(clips.getBytes(StandardCharsets.UTF_8)));
        } finally {
            engine.removePrintWriter("test");
        }
        return out.toString().strip().replace(System.lineSeparator(), "|");
    }

    // ---- 5.1: an object asserted under its superclass's template

    @Test
    public void anObjectOfASubclassKeepsItsFact() throws Exception {
        Rete engine = new Rete();
        try {
            engine.declareObject(Bean.class, "bean");
            SubBean bean = new SubBean();
            engine.assertObject(bean, "bean", false, true);
            run(engine, "(defrule r (bean (count ?c)) => (printout t \"count \" ?c crlf))");
            assertEquals("count 1", run(engine, "(fire)"));
            bean.setCount(5);
            assertEquals("count 5", run(engine, "(fire)"));
            assertEquals(
                    "count 7",
                    run(
                            engine,
                            "(bind ?f (nth$ 1 (find-fact ((?b bean)) TRUE)))"
                                    + "(modify ?f (count 7))(fire)"));
            assertEquals(7, bean.getCount());
            engine.retractObject(bean);
            assertEquals(0, bean.listeners());
            bean.setCount(9);
            assertEquals("", run(engine, "(fire)"));
        } finally {
            engine.close();
        }
    }
}
