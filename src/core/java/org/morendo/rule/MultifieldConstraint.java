package org.morendo.rule;

import org.morendo.rete.Constants;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A multislot pattern written as a sequence of fields, {@code (items $?a b $?c)}, {@code (items ?x
 * ?)} or {@code (items)}. Each element is one field ({@code b}, {@code ~b}, {@code ?x}, {@code ?},
 * {@code ?x&:(> ?x 3)}) or a sequence of fields ({@code $?a}, {@code $?}), with the constraints
 * written for it.
 *
 * <p>The rule compiler gives the elements the columns after the template's slots, starting at
 * {@link #getBase()}: a {@code MultifieldNode} splits the list into every segmentation the
 * single-field and multifield elements allow, one partial match each, and puts element {@code i} at
 * column {@code base + i}. The elements' own constraints then test those columns like slots,
 * through the usual alpha nodes, bindings and joins.
 */
public final class MultifieldConstraint implements Constraint {

    /**
     * One element of the sequence.
     *
     * @param multi whether it takes any number of fields ({@code $?x}, {@code $?}) or exactly one
     * @param constraints the constraints written for it; none for a wildcard
     */
    public record Element(boolean multi, List<Constraint> constraints) {
        public Element {
            constraints = List.copyOf(constraints);
        }
    }

    private String name;

    private final List<Element> elements = new ArrayList<>();

    private String text = "";

    private int base = -1;

    public String getName() {
        return this.name;
    }

    public void setName(String name) {
        this.name = name;
    }

    /** The elements; the value of the constraint. */
    public Object getValue() {
        return getElements();
    }

    public void setValue(Object val) {
        // the elements are added one at a time
    }

    public List<Element> getElements() {
        return Collections.unmodifiableList(this.elements);
    }

    public void addElement(boolean multi, List<Constraint> constraints) {
        this.elements.add(new Element(multi, constraints));
    }

    /** Whether the elements are all single fields. */
    public boolean isFixedLength() {
        return this.elements.stream().noneMatch(Element::multi);
    }

    /** The pattern as written, for printing. */
    public void setText(String text) {
        this.text = text;
    }

    /** The column of the first element, -1 until the rule is compiled. */
    public int getBase() {
        return this.base;
    }

    public void setBase(int base) {
        this.base = base;
    }

    /** A sequence tests no column of its own. */
    public int getColumn() {
        return -1;
    }

    public void setColumn(int column) {
        // the elements have the columns
    }

    public String toPPString() {
        return "    ("
                + this.name
                + (this.text.isEmpty() ? "" : " " + this.text)
                + ")"
                + Constants.LINEBREAK;
    }
}
