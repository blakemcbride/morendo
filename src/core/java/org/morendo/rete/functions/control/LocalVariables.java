package org.morendo.rete.functions.control;

import org.morendo.rete.Rete;
import org.morendo.rete.WorkingMemory;

/**
 * The variables a loop or a fact-set query binds for its own turns. They are local to it, as in
 * CLIPS: a variable, deffunction parameter, rule variable or outer loop variable of the same name
 * has its own value again when the loop ends. Make one before the first turn and call {@link
 * #restore()} in a finally block.
 */
public final class LocalVariables {

    private final WorkingMemory memory;
    private final String[] names;
    private final Object[] values;
    private final boolean[] rebound;

    public LocalVariables(Rete engine, String... names) {
        this.memory = engine.getWorkingMemory();
        this.names = names;
        this.values = new Object[names.length];
        this.rebound = new boolean[names.length];
        for (int idx = 0; idx < names.length; idx++) {
            this.values[idx] = this.memory.getBinding(names[idx]);
            this.rebound[idx] = this.memory.isRebound(names[idx]);
        }
    }

    /** Gives every variable the value it had, or none. */
    public void restore() {
        for (int idx = 0; idx < this.names.length; idx++) {
            String name = this.names[idx];
            // back to what the scope itself gives the name: a rule's pattern value, a function's
            // argument, nothing
            this.memory.unbind(name);
            Object value = this.values[idx];
            if (value != null && (this.rebound[idx] || value != this.memory.getBinding(name))) {
                // the value came from a (bind) before the loop
                this.memory.setBindingValue(name, value);
            }
        }
    }
}
