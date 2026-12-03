package org.morendo.rete;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * A map keyed by object identity that keeps insertion order: the engine's map from asserted Java
 * objects to their shadow facts. A bean whose {@code hashCode} depends on its properties stays
 * findable after a setter changes them (a LinkedHashMap lost it, so the object could be neither
 * modified nor retracted), and two equal but distinct beans are two objects.
 */
public final class IdentityLinkedMap<V> extends AbstractMap<Object, V> {

    private static final class Key {
        private final Object ref;

        Key(Object ref) {
            this.ref = ref;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && k.ref == this.ref;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this.ref);
        }
    }

    private final LinkedHashMap<Key, V> map = new LinkedHashMap<>();

    @Override
    public V get(Object key) {
        return this.map.get(new Key(key));
    }

    @Override
    public boolean containsKey(Object key) {
        return this.map.containsKey(new Key(key));
    }

    @Override
    public V put(Object key, V value) {
        return this.map.put(new Key(key), value);
    }

    @Override
    public V remove(Object key) {
        return this.map.remove(new Key(key));
    }

    @Override
    public int size() {
        return this.map.size();
    }

    @Override
    public void clear() {
        this.map.clear();
    }

    @Override
    public Set<Map.Entry<Object, V>> entrySet() {
        return new AbstractSet<>() {
            @Override
            public Iterator<Map.Entry<Object, V>> iterator() {
                Iterator<Map.Entry<Key, V>> it = IdentityLinkedMap.this.map.entrySet().iterator();
                return new Iterator<>() {
                    @Override
                    public boolean hasNext() {
                        return it.hasNext();
                    }

                    @Override
                    public Map.Entry<Object, V> next() {
                        Map.Entry<Key, V> e = it.next();
                        return new Map.Entry<>() {
                            @Override
                            public Object getKey() {
                                return e.getKey().ref;
                            }

                            @Override
                            public V getValue() {
                                return e.getValue();
                            }

                            @Override
                            public V setValue(V value) {
                                return e.setValue(value);
                            }
                        };
                    }

                    @Override
                    public void remove() {
                        it.remove();
                    }
                };
            }

            @Override
            public int size() {
                return IdentityLinkedMap.this.map.size();
            }
        };
    }
}
