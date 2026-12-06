package org.morendo.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.ServletContext;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.morendo.rete.Rete;
import org.morendo.rete.util.IOUtilities;

import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.List;

/**
 * JSON data expects an array of objects that match the name. If you have multiple types of initial
 * data, organize it in separate files. Each file should only have 1 type. The class uses Jackson
 * Databind to read the data. The name should be the fully qualified classname.
 *
 * @author peter
 * @param <T>
 * @param <T>
 */
public class JSONData<T> implements InitialData {

    @JsonIgnore private transient Logger log = LogManager.getLogger(JSONData.class);
    private String name = null;
    private String url;
    private volatile List<Object> data = null;
    @JsonIgnore private static ObjectMapper mapper = new ObjectMapper();
    @JsonIgnore private ServletContext servletCtx = null;

    public JSONData() {}

    @JsonIgnore
    public void setServletContext(ServletContext ctx) {
        this.servletCtx = ctx;
    }

    @Override
    public void setName(String name) {
        this.name = name;
    }

    @Override
    public String getName() {
        return this.name;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    @JsonIgnore
    @Override
    public String getDataType() {
        return InitialData.JSON;
    }

    @Override
    public Object getData() {
        return this.data;
    }

    public void setData(List<Object> data) {
        this.data = data;
    }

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

    /** Whether the data came from the URL, and not with the configuration. */
    @JsonIgnore private transient boolean read = false;

    @Override
    public synchronized boolean refresh() {
        if (this.data != null && !this.read) {
            return true;
        }
        if (this.name == null || this.url == null) {
            return false;
        }
        try {
            List<Object> read = loadJsonData(this.url, dataClass(this.name));
            if (read == null) {
                return false;
            }
            this.data = read;
            this.read = true;
            return true;
        } catch (ClassNotFoundException e) {
            log.warn("json data " + this.url + ": no class " + e.getMessage());
            return false;
        }
    }

    @Override
    public synchronized void forget() {
        if (this.read) {
            this.data = null;
            this.read = false;
        }
    }

    @Override
    public boolean loadData(Rete engine) {
        if (this.data == null) {
            refresh();
        }
        List<Object> data = this.data;
        if (data != null) {
            // each engine its own copies of the objects
            return this.engines.assertCopies(engine, data, log);
        }
        return false;
    }

    @Override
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

    @JsonIgnore private final transient EngineObjects engines = new EngineObjects();

    @JsonIgnore
    public List<Object> loadJsonData(String url, Class<?> T) {
        try {
            if (url.startsWith("http://")) {
                try {
                    URL urlObject = IOUtilities.toURL(url);
                    InputStream input = urlObject.openStream();
                    @SuppressWarnings("unchecked")
                    List<Object> data =
                            (List<Object>)
                                    mapper.readValue(
                                            input,
                                            mapper.getTypeFactory()
                                                    .constructCollectionType(List.class, T));
                    return data;
                } catch (MalformedURLException e) {
                    Logger log = LogManager.getLogger(JSONData.class);
                    log.fatal(e.toString(), e);
                } catch (IOException e) {
                    Logger log = LogManager.getLogger(JSONData.class);
                    log.fatal(e.toString(), e);
                }
            } else if (url.startsWith("/WEB-INF")) {
                InputStream input = this.servletCtx.getResourceAsStream(url);
                @SuppressWarnings("unchecked")
                List<Object> data =
                        (List<Object>)
                                mapper.readValue(
                                        input,
                                        mapper.getTypeFactory()
                                                .constructCollectionType(List.class, T));
                return data;
            } else {
                try (Reader fileReader = new FileReader(url)) {
                    @SuppressWarnings("unchecked")
                    List<Object> data =
                            (List<Object>)
                                    mapper.readValue(
                                            fileReader,
                                            mapper.getTypeFactory()
                                                    .constructCollectionType(List.class, T));
                    return data;
                }
            }
        } catch (Exception e) {
            Logger log = LogManager.getLogger(JSONData.class);
            log.fatal(e.toString(), e);
        }
        return null;
    }
}
