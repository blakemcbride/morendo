package org.morendo.service;

/**
 * The concrete class implementing the interface should know how to get the data and load it. This
 * way, the RuleApplication class doesn't have to know how to handle different types of data or what
 * should get asserted. This is especially important in the case of big object graphs.
 *
 * @author Peter Lin
 */
public interface InitialData {
    public static final String DEFFACTS = "deffacts";
    public static final String OBJECTS = "objects";
    public static final String DATASET = "dataset";
    public static final String JSON = "json";

    void setName(String name);

    String getName();

    String getDataType();

    /**
     * The data could be a list of objects, raw text or some other form.
     *
     * @return
     */
    Object getData();

    boolean loadData(org.morendo.rete.Rete engine);

    /** Reads the data again and gives the engine the new data in the place of the old. */
    boolean reloadData(org.morendo.rete.Rete engine);

    /**
     * Reads the data from its file or URL again, for the engines loaded from now on; false when
     * that fails, and the data stays what it was. Data that is in the configuration itself, or that
     * every load reads, has nothing to read again.
     */
    default boolean refresh() {
        return true;
    }

    /** Forgets what was read from a file or URL, so the next load reads it. */
    default void forget() {}
}
