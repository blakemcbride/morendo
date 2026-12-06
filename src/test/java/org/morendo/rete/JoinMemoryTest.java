package org.morendo.rete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The memory a join finds its partners in (Bugs-03 2.4). */
public class JoinMemoryTest {

    private static EqHashIndex index(Object... values) {
        return new EqHashIndex(values);
    }

    private static List<String> matching(JoinMemory<String, String> memory, Object... values) {
        return new ArrayList<>(memory.matching(index(values)));
    }

    @Test
    public void findsEntriesByValueInTheOrderTheyCame() {
        Map<String, Object> values = new HashMap<>(Map.of("a", 1L, "b", 2L, "c", 1.0, "d", 1));
        JoinMemory<String, String> memory =
                new JoinMemory<>(new LinkedHashMap<>(), key -> index(values.get(key)));
        for (String key : List.of("c", "b", "a", "d")) {
            memory.put(key, key.toUpperCase());
        }
        assertEquals(List.of("C", "A", "D"), matching(memory, 1));
        assertEquals(List.of("B"), matching(memory, 2L));
        assertEquals(List.of(), matching(memory, 3L));
        assertEquals(List.of("C", "B", "A", "D"), new ArrayList<>(memory.values()));

        // an entry is found, and removed, under the values it came with
        values.put("a", 2L);
        assertEquals(List.of("C", "A", "D"), matching(memory, 1));
        assertEquals("A", memory.remove("a"));
        assertEquals(List.of("C", "D"), matching(memory, 1));
        assertNull(memory.remove("a"));

        // put again: in its place with the same values, under the new ones otherwise
        assertEquals("C", memory.put("c", "C2"));
        assertEquals(List.of("C2", "D"), matching(memory, 1));
        values.put("c", 2L);
        memory.put("c", "C3");
        assertEquals(List.of("D"), matching(memory, 1));
        assertEquals(List.of("B", "C3"), matching(memory, 2));
        assertEquals(3, memory.size());

        memory.clear();
        assertEquals(0, memory.size());
        assertEquals(List.of(), matching(memory, 2));
    }

    @Test
    public void aJoinThatComparesNothingFindsEveryEntry() {
        JoinMemory<String, String> memory = new JoinMemory<>(new LinkedHashMap<>(), key -> index());
        memory.put("b", "B");
        memory.put("a", "A");
        assertEquals(List.of("B", "A"), matching(memory));
        memory.remove("b");
        assertEquals(List.of("A"), matching(memory));
    }

    @Test
    public void entriesAreRemovedOnlyThroughTheMemory() {
        JoinMemory<String, String> memory =
                new JoinMemory<>(new LinkedHashMap<>(), key -> index(key));
        memory.put("a", "A");
        Iterator<String> values = memory.values().iterator();
        values.next();
        assertThrows(UnsupportedOperationException.class, values::remove);
        assertEquals(List.of("A"), matching(memory, "a"));
    }
}
