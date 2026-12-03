package org.morendo.service;

import com.fasterxml.jackson.annotation.JsonIgnore;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;
import org.morendo.rete.functions.io.LoadFactsFunction;

import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;

/**
 * The implementation uses load-facts to load the data
 *
 * @author Peter Lin
 */
public class ClipsInitialData implements InitialData {

    @JsonIgnore private transient Logger log = null;
    @JsonIgnore private String data = null;
    @JsonIgnore private String cacheFile = null;
    private String name = null;
    private String url = null;

    public ClipsInitialData() {
        super();
        log = LogManager.getLogger(ClipsInitialData.class);
    }

    public Object getData() {
        return data;
    }

    @JsonIgnore
    public String getDataType() {
        return DEFFACTS;
    }

    public void setName(String text) {
        this.name = text;
    }

    public String getName() {
        return this.name;
    }

    public void setURL(String text) {
        this.url = text;
    }

    public String getURL() {
        return this.url;
    }

    /**
     * the load process needs to be atomic, so that in the event there is an error, the entire data
     * set is rolled back.
     */
    public boolean loadData(Rete engine) {
        if (log == null) {
            log = LogManager.getLogger(ClipsInitialData.class);
        }
        boolean loaded = true;
        try {
            LoadFactsFunction load =
                    (LoadFactsFunction) engine.findFunction(LoadFactsFunction.LOAD);
            Parameter[] parameters = new Parameter[1];
            parameters[0] = new ValueParam(ValueType.STRING, cacheFile != null ? cacheFile : url);
            // load-facts answers FALSE for a missing file or a parse error
            org.morendo.rete.ReturnVector rv = load.executeFunction(engine, parameters);
            loaded =
                    rv != null
                            && rv.firstReturnValue() != null
                            && Boolean.TRUE.equals(rv.firstReturnValue().getValue());
        } catch (Exception e) {
            log.error(e.toString(), e);
            loaded = false;
        }
        return loaded;
    }

    public boolean reloadData(Rete engine) {
        engine.clearFacts();
        engine.clearObjects();
        return loadData(engine);
    }

    /** Method writes the file to a cache directory for backup just in case */
    protected void serializeArrayToDisk() {
        cacheFile = "./cache/data/" + this.name + ".bin";
        FileOutputStream fos;
        try {
            fos = new FileOutputStream(cacheFile);
            ObjectOutputStream output = new ObjectOutputStream(fos);
            output.writeObject(this.data);
            output.close();
            data = null;
        } catch (FileNotFoundException e) {
            log.info(e.toString(), e);
        } catch (IOException e) {
            log.info(e.toString(), e);
        }
    }
}
