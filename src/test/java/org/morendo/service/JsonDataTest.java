package org.morendo.service;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.servlet.ServletContext;

import org.junit.jupiter.api.Test;

import woolfel.examples.model.Account;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class JsonDataTest {

    @Test
    public void testLoadJson() {
        JSONData<Object> jdata = new JSONData<>();
        jdata.setName("org.morendo.examples.model.Account");
        jdata.setUrl("./samples/configuration/accounts.json");

        jdata.setData(jdata.loadJsonData(jdata.getUrl(), Account.class));

        assertNotNull(jdata.getData());
        System.out.println("count: " + ((List<?>) jdata.getData()).size());
    }

    // ---- Bugs-03 8.14: any location but a path or http:// was taken for a file name

    @Test
    public void jsonDataIsReadFromAnyLocation() throws Exception {
        Path file = Path.of("samples/configuration/accounts.json");
        JSONData<Object> data = new JSONData<>();
        int count = data.loadJsonData(file.toString(), Account.class).size();
        assertTrue(count > 0);
        String uri = file.toUri().toString();
        assertTrue(uri.startsWith("file:"), uri);
        assertEquals(count, data.loadJsonData(uri, Account.class).size());
        assertNull(data.loadJsonData("classpath:no/such.json", Account.class));

        boolean[] closed = {false};
        InputStream resource =
                new ByteArrayInputStream(Files.readAllBytes(file)) {
                    @Override
                    public void close() {
                        closed[0] = true;
                    }
                };
        data.setServletContext(
                (ServletContext)
                        Proxy.newProxyInstance(
                                JsonDataTest.class.getClassLoader(),
                                new Class<?>[] {ServletContext.class},
                                (proxy, method, args) ->
                                        "/WEB-INF/accounts.json".equals(args[0])
                                                ? resource
                                                : null));
        assertEquals(count, data.loadJsonData("/WEB-INF/accounts.json", Account.class).size());
        assertTrue(closed[0]);
        assertNull(data.loadJsonData("/WEB-INF/other.json", Account.class));
    }
}
