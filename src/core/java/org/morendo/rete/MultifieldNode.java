package org.morendo.rete;

import org.morendo.rete.exception.AssertException;
import org.morendo.rete.exception.RetractException;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * The alpha node of a multislot pattern written as a sequence of fields, {@code (items $?a b $?c)}:
 * it splits the slot's list every way the pattern's single-field and multifield elements allow and
 * passes each segmentation on as a {@link MultifieldFact}, element {@code i} at column {@code base
 * + i}. The elements' constraints are the alpha nodes after this one. Segmentations come with the
 * earlier sequences shortest first, as CLIPS makes them.
 */
public class MultifieldNode extends BaseAlpha {

    private final String slotName;

    private final int slot;

    private final int base;

    private final boolean[] multi;

    private String hashstring = null;

    /**
     * @param slotName the multislot
     * @param slot its column
     * @param base the column of the first element
     * @param multi for each element, whether it takes any number of fields
     */
    public MultifieldNode(int id, String slotName, int slot, int base, boolean[] multi) {
        super(id);
        this.slotName = slotName;
        this.slot = slot;
        this.base = base;
        this.multi = multi.clone();
    }

    public void assertFact(Fact fact, Rete engine, WorkingMemory mem) throws AssertException {
        MultifieldMemory memory = mem.getAlphaMemory(this);
        if (memory.segments(fact) != null) {
            return;
        }
        List<MultifieldFact> made = new ArrayList<>();
        Object[] list = fields(fact.getSlotValue(this.slot));
        split(list, 0, 0, new Object[this.multi.length], fact, made);
        memory.put(fact, made);
        for (MultifieldFact m : made) {
            propogateAssert(m, engine, mem);
        }
    }

    public void retractFact(Fact fact, Rete engine, WorkingMemory mem) throws RetractException {
        MultifieldMemory memory = mem.getAlphaMemory(this);
        List<MultifieldFact> made = memory.remove(fact);
        if (made != null) {
            for (MultifieldFact m : made) {
                propogateRetract(m, engine, mem);
            }
        }
    }

    /** The fields of a multislot's value: an array or a collection, nil for none. */
    static Object[] fields(Object value) {
        if (value == null || Constants.NIL_SYMBOL.equals(value)) {
            return new Object[0];
        }
        if (value instanceof Object[] array) {
            return array;
        }
        if (value.getClass().isArray()) {
            Object[] boxed = new Object[Array.getLength(value)];
            for (int idx = 0; idx < boxed.length; idx++) {
                boxed[idx] = Array.get(value, idx);
            }
            return boxed;
        }
        if (value instanceof Collection<?> c) {
            return c.toArray();
        }
        return new Object[] {value};
    }

    private void split(
            Object[] list,
            int element,
            int pos,
            Object[] current,
            Fact fact,
            List<MultifieldFact> out) {
        if (element == this.multi.length) {
            if (pos == list.length) {
                out.add(new MultifieldFact(fact, this.base, current.clone()));
            }
            return;
        }
        if (!this.multi[element]) {
            if (pos < list.length) {
                current[element] = list[pos];
                split(list, element + 1, pos + 1, current, fact, out);
            }
            return;
        }
        int singlesAfter = 0;
        boolean sequenceAfter = false;
        for (int idx = element + 1; idx < this.multi.length; idx++) {
            if (this.multi[idx]) {
                sequenceAfter = true;
            } else {
                singlesAfter++;
            }
        }
        int longest = list.length - pos - singlesAfter;
        if (longest < 0) {
            return;
        }
        int shortest = sequenceAfter ? 0 : longest;
        for (int len = shortest; len <= longest; len++) {
            current[element] = Arrays.copyOfRange(list, pos, pos + len, Object[].class);
            split(list, element + 1, pos + len, current, fact, out);
        }
    }

    public String hashString() {
        if (this.hashstring == null) {
            StringBuilder buf = new StringBuilder("multifield:");
            buf.append(this.slot).append(':').append(this.base).append(':');
            for (boolean m : this.multi) {
                buf.append(m ? '$' : '?');
            }
            this.hashstring = buf.toString();
        }
        return this.hashstring;
    }

    public String toPPString() {
        return "node-"
                + this.nodeID
                + "> multifield slot("
                + this.slotName
                + ") "
                + hashString().substring(hashString().lastIndexOf(':') + 1)
                + " - useCount="
                + this.useCount;
    }

    public String toString() {
        return "multifield slot("
                + this.slot
                + ") "
                + hashString()
                + " - useCount="
                + this.useCount;
    }
}
