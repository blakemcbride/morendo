/*
 * Copyright 2002-2008 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://jamocha.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.rete;

import java.util.AbstractMap;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The memory of one side of a join: the tuples or facts that entered it, in the order they came as
 * in every node memory, and also by the values the join compares for equality, so that a fact on
 * the other side finds its partners without reading them all.
 *
 * <p>An entry stays under the values it came with: an object asserted without a shadow fact may
 * have changed since.
 */
public final class JoinMemory<K, V> extends AbstractMap<K, V> {

    private final Map<K, V> entries;

    /** The values to find an entry by; none in a join that compares nothing for equality. */
    private final Function<K, EqHashIndex> indexer;

    private final Map<K, EqHashIndex> indexes = new HashMap<>();

    private final Map<EqHashIndex, Map<K, V>> buckets = new HashMap<>();

    /**
     * @param entries an empty map that keeps the order
     * @param indexer the values of an entry's key
     */
    JoinMemory(Map<K, V> entries, Function<K, EqHashIndex> indexer) {
        this.entries = entries;
        this.indexer = indexer;
    }

    /** The entries with these values, in the order they came; every entry when there are none. */
    public Collection<V> matching(EqHashIndex index) {
        if (index.isEmpty()) {
            return this.entries.values();
        }
        Map<K, V> bucket = this.buckets.get(index);
        return bucket == null ? List.of() : bucket.values();
    }

    /** The values an entry came with, for {@link #matching} on the other side of the join. */
    public EqHashIndex indexOf(K key) {
        return this.indexes.get(key);
    }

    @Override
    public V put(K key, V value) {
        EqHashIndex index = this.indexer.apply(key);
        EqHashIndex before = this.indexes.put(key, index);
        if (before != null && !before.equals(index)) {
            removeFromBucket(before, key);
        }
        if (!index.isEmpty()) {
            // most hold one entry
            this.buckets.computeIfAbsent(index, i -> new LinkedHashMap<>(2)).put(key, value);
        }
        return this.entries.put(key, value);
    }

    @Override
    public V remove(Object key) {
        EqHashIndex index = this.indexes.remove(key);
        if (index != null) {
            removeFromBucket(index, key);
        }
        return this.entries.remove(key);
    }

    private void removeFromBucket(EqHashIndex index, Object key) {
        Map<K, V> bucket = this.buckets.get(index);
        if (bucket != null) {
            bucket.remove(key);
            if (bucket.isEmpty()) {
                this.buckets.remove(index);
            }
        }
    }

    @Override
    public V get(Object key) {
        return this.entries.get(key);
    }

    @Override
    public boolean containsKey(Object key) {
        return this.entries.containsKey(key);
    }

    @Override
    public int size() {
        return this.entries.size();
    }

    @Override
    public void clear() {
        this.entries.clear();
        this.indexes.clear();
        this.buckets.clear();
    }

    /** Not to be changed: the buckets would keep what it removes. */
    @Override
    public Set<Map.Entry<K, V>> entrySet() {
        return Collections.unmodifiableMap(this.entries).entrySet();
    }
}
