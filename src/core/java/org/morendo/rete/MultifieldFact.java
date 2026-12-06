package org.morendo.rete;

/**
 * One way a multislot pattern splits a fact's list, {@code (items $?a b $?c)}: the fact, with the
 * fields of the pattern's elements at the columns after the template's slots. A {@link
 * MultifieldNode} makes one per segmentation and passes it on in place of the fact; everything else
 * is the fact's. Two are equal only when they are the same object, which is how the node retracts
 * exactly what it asserted.
 */
public final class MultifieldFact implements Fact {

    private static final long serialVersionUID = 1L;

    private final Fact fact;

    private final int base;

    /** Not serialized: a segmentation lives only in the network's memories. */
    private final transient Object[] fields;

    /**
     * @param fact the fact, or the segmentation of another multislot of the same pattern
     * @param base the column of the first field
     * @param fields one value per element: a field, or an array for a sequence
     */
    public MultifieldFact(Fact fact, int base, Object[] fields) {
        this.fact = fact;
        this.base = base;
        this.fields = fields;
    }

    /** The fields the segmentation gives the pattern's elements. */
    Object[] getFields() {
        return this.fields;
    }

    public Object getSlotValue(int id) {
        if (id >= this.base && id < this.base + this.fields.length) {
            return this.fields[id - this.base];
        }
        return this.fact.getSlotValue(id);
    }

    public int getSlotId(String name) {
        return this.fact.getSlotId(name);
    }

    public Object getObjectInstance() {
        return this.fact.getObjectInstance();
    }

    public String toFactString() {
        return this.fact.toFactString();
    }

    public long getFactId() {
        return this.fact.getFactId();
    }

    public void updateSlots(Rete engine, BaseSlot[] slots) {
        this.fact.updateSlots(engine, slots);
    }

    public Template getDeftemplate() {
        return this.fact.getDeftemplate();
    }

    public void clear() {
        // the fact is cleared by its owner
    }

    public long timeStamp() {
        return this.fact.timeStamp();
    }

    public long getRecency() {
        return this.fact.getRecency();
    }

    public void setRecency(long recency) {
        // the fact's recency is set when the fact is asserted
    }

    public EqualityIndex equalityIndex() {
        return this.fact.equalityIndex();
    }

    public void setFactId(Rete engine) {
        // a segmentation has the fact's id
    }

    public void resetID(Fact fact) {
        // a segmentation has the fact's id
    }

    public boolean slotEquals(Fact fact) {
        return this.fact.slotEquals(fact);
    }

    public int slotHash() {
        return this.fact.slotHash();
    }

    public Fact base() {
        return this.fact.base();
    }

    public String toString() {
        return this.fact.toString();
    }
}
