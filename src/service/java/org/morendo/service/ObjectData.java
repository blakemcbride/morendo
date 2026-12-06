package org.morendo.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.morendo.rete.Rete;
import org.morendo.rete.util.IOUtilities;

import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

public class ObjectData implements InitialData {

    @JsonIgnore private transient Logger log = LogManager.getLogger(ObjectData.class);
    private String name;
    private transient volatile List<Object> data = null;
    private String url;
    @JsonIgnore private static ObjectMapper mapper = new ObjectMapper();

    public ObjectData() {}

    public Object getData() {
        return data;
    }

    public void setData(List<Object> data) {
        this.data = data;
    }

    public List<Object> getObjectList() {
        return this.data;
    }

    @JsonIgnore
    public String getDataType() {
        return OBJECTS;
    }

    public String getName() {
        return name;
    }

    @JsonIgnore private final transient EngineObjects engines = new EngineObjects();

    /** The application whose class loader finds the data's class; set when it builds its loader. */
    @JsonIgnore private transient RuleApplication application;

    @JsonIgnore
    public void setRuleApplication(RuleApplication application) {
        this.application = application;
    }

    /**
     * The class through the application's class loader, which also sees the model URLs
     * (Class.forName did not, so models reachable only through them could not be loaded).
     */
    private Class<?> dataClass(String className) throws ClassNotFoundException {
        if (this.application != null) {
            Class<?> type = this.application.findClass(className);
            if (type == null) {
                throw new ClassNotFoundException(className);
            }
            return type;
        }
        return Class.forName(className);
    }

    @JsonIgnore
    public boolean loadData(Rete engine) {
        if (this.data == null) {
            // the data is null, try to load it from the URL
            refresh();
        }
        List<Object> data = this.data;
        if (data != null) {
            // each engine its own copies of the objects
            return this.engines.assertCopies(engine, data, log);
        }
        return false;
    }

    @JsonIgnore
    public boolean reloadData(Rete engine) {
        if (!refresh()) {
            return false;
        }
        List<Object> data = this.data;
        if (data != null) {
            return this.engines.reassert(engine, data, log);
        }
        return false;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    /** Whether the data came from the URL, and not from setData. */
    @JsonIgnore private transient boolean read = false;

    @Override
    public synchronized boolean refresh() {
        if (this.data != null && !this.read) {
            return true;
        }
        if (this.url == null) {
            return false;
        }
        // the name is the class of the objects: read untyped, they were maps, which match no
        // template, so nothing was asserted
        Class<?> type = null;
        if (this.name != null) {
            try {
                type = dataClass(this.name);
            } catch (ClassNotFoundException e) {
                log.error("object data " + this.url + ": no class " + this.name);
                return false;
            }
        }
        List<Object> read = ObjectData.loadObjectData(this.url, type);
        if (read == null) {
            return false;
        }
        this.data = read;
        this.read = true;
        return true;
    }

    @Override
    public synchronized void forget() {
        if (this.read) {
            this.data = null;
            this.read = false;
        }
    }

    /**
     * Convienant static method for reading XML to a List of java objects. The method checks to see
     * if the URL begins with http:// and handle it appropriately.
     *
     * @param url
     * @return
     */
    // @SuppressWarnings("unchecked")
    @JsonIgnore
    public static List<Object> loadObjectData(String url) {
        return loadObjectData(url, null);
    }

    /** Reads a JSON list of objects of the given class (untyped when it is null). */
    @JsonIgnore
    public static List<Object> loadObjectData(String url, Class<?> type) {
        com.fasterxml.jackson.databind.JavaType listType =
                type == null
                        ? mapper.getTypeFactory().constructCollectionType(List.class, Object.class)
                        : mapper.getTypeFactory().constructCollectionType(List.class, type);
        // closed however the read ends
        try (InputStream input = IOUtilities.open(url)) {
            List<Object> data = mapper.readValue(input, listType);
            return data;
        } catch (Exception e) {
            Logger log = LogManager.getLogger(ObjectData.class);
            log.fatal(e.toString(), e);
        }
        return null;
    }

    /**
     * Convienant static method for saving a List of java objects to XML format using XStream.
     *
     * @param filename
     * @param data
     */
    @JsonIgnore
    public static void saveObjectData(String filename, List<?> data) {
        try (FileWriter writer = new FileWriter(filename)) {
            mapper.writeValue(writer, data);
        } catch (IOException e) {
            Logger log = LogManager.getLogger(ObjectData.class);
            log.fatal(e.toString(), e);
        }
    }
}
