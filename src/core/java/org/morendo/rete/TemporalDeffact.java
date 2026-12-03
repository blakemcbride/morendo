package org.morendo.rete;

public class TemporalDeffact extends Deffact implements TemporalFact {

    /** */
    private static final long serialVersionUID = 1L;

    protected long effectiveTime = 0;
    protected long expirationTime = 0;
    protected String sourceURL = null;
    protected String serviceType = null;
    protected int validity;

    public TemporalDeffact(Deftemplate template, Object instance, BaseSlot[] values, long id) {
        super(template, instance, values, id);
    }

    @Override
    public Deffact copyForModify() {
        TemporalDeffact copy =
                new TemporalDeffact((Deftemplate) deftemplate, this.objInstance, copySlots(), id);
        copy.effectiveTime = this.effectiveTime;
        copy.expirationTime = this.expirationTime;
        copy.sourceURL = this.sourceURL;
        copy.serviceType = this.serviceType;
        copy.validity = this.validity;
        return copy;
    }

    /** A copy for a new fact (duplicate, a rule's assert) keeps the temporal window. */
    @Override
    public Deffact cloneFact() {
        Deffact plain = super.cloneFact();
        TemporalDeffact copy =
                new TemporalDeffact((Deftemplate) deftemplate, plain.objInstance, plain.slots, -1);
        copy.effectiveTime = this.effectiveTime;
        copy.expirationTime = this.expirationTime;
        copy.sourceURL = this.sourceURL;
        copy.serviceType = this.serviceType;
        copy.validity = this.validity;
        copy.equalityIndex();
        return copy;
    }

    public long getEffectiveTime() {
        return this.effectiveTime;
    }

    public long getExpirationTime() {
        return this.expirationTime;
    }

    public String getServiceType() {
        return this.serviceType;
    }

    public String getSource() {
        return this.sourceURL;
    }

    public int getValidity() {
        return this.validity;
    }

    public void setEffectiveTime(long time) {
        this.effectiveTime = time;
    }

    public void setExpirationTime(long time) {
        this.expirationTime = time;
    }

    public void setServiceType(String type) {
        this.serviceType = type;
    }

    public void setSource(String url) {
        this.sourceURL = url;
    }

    public void setValidity(int valid) {
        this.validity = valid;
    }

    public String toFactString() {
        StringBuilder buf = new StringBuilder();
        buf.append("f-" + id + " (" + this.deftemplate.getName());
        if (this.slots.length > 0) {
            buf.append(" ");
        }
        for (int idx = 0; idx < this.slots.length; idx++) {
            buf.append(
                    "("
                            + this.slots[idx].getName()
                            + " "
                            + ConversionUtils.formatSlot(this.slots[idx].value)
                            + ") ");
        }
        // append the temporal attributes
        buf.append("(" + TemporalFact.EFFECTIVE + " " + this.effectiveTime + ")");
        buf.append("(" + TemporalFact.EXPIRATION + " " + this.expirationTime + ")");
        buf.append("(" + TemporalFact.SERVICE_TYPE + " " + this.serviceType + ")");
        buf.append("(" + TemporalFact.SOURCE + " " + this.sourceURL + ")");
        buf.append("(" + TemporalFact.VALIDITY + " " + this.validity + ")");
        buf.append(")");
        return buf.toString();
    }

    /** the class overrides the method to include the additional attributes. */
    public String toPPString() {
        StringBuilder buf = new StringBuilder();
        buf.append("(" + this.deftemplate.getName());
        if (this.slots.length > 0) {
            buf.append(" ");
        }
        for (int idx = 0; idx < this.slots.length; idx++) {
            if (this.slots[idx].value instanceof BoundParam) {
                BoundParam bp = (BoundParam) this.slots[idx].value;
                buf.append("(" + this.slots[idx].getName() + " ?" + bp.getVariableName() + ") ");
            } else {
                buf.append(
                        "("
                                + this.slots[idx].getName()
                                + " "
                                + ConversionUtils.formatSlot(this.slots[idx].value)
                                + ") ");
            }
        }
        // append the temporal attributes
        buf.append("(" + TemporalFact.EFFECTIVE + " " + this.effectiveTime + ")");
        buf.append("(" + TemporalFact.EXPIRATION + " " + this.expirationTime + ")");
        buf.append("(" + TemporalFact.SERVICE_TYPE + " " + this.serviceType + ")");
        buf.append("(" + TemporalFact.SOURCE + " " + this.sourceURL + ")");
        buf.append("(" + TemporalFact.VALIDITY + " " + this.validity + ") ");
        buf.append(")");
        return buf.toString();
    }
}
