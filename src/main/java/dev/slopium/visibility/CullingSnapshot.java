package dev.slopium.visibility;

import java.util.AbstractMap;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * One producer, then read-only publication to EntityCulling. Compare the exact
 * ordered putAll input, including duplicate positions. No mutable chunk maps
 * or entry iterators cross the thread boundary.
 */
public final class CullingSnapshot<K,V> extends AbstractMap<K,V> implements BiConsumer<K,V> {
    private Object[] pairs;
    private int used;
    private boolean matching;
    private Map<K,V> index;
    private boolean sealed;
    public static long reused, rebuilt;

    public CullingSnapshot(CullingSnapshot<K,V> previous) {
        matching = previous != null && previous.sealed && previous.used == previous.pairs.length;
        pairs = matching ? previous.pairs : new Object[256];
        if (matching) index = previous.index;
    }

    @Override public void putAll(Map<? extends K,? extends V> chunk) {
        if (sealed) throw new IllegalStateException("Published snapshot");
        chunk.forEach(this);
    }

    @Override public void accept(K key, V value) {
        if (sealed) throw new IllegalStateException("Published snapshot");
        if (matching) {
            if (used < pairs.length && pairs[used] == key && pairs[used+1] == value) {
                used += 2;
                return;
            }
            pairs = Arrays.copyOf(pairs, Math.max(256, pairs.length));
            matching = false;
        }
        if (used == pairs.length) pairs = Arrays.copyOf(pairs, used*2);
        pairs[used++] = key;
        pairs[used++] = value;
    }

    @SuppressWarnings("unchecked")
    public synchronized void seal() {
        if (sealed) return;
        if (matching && used == pairs.length) {
            reused++;
        } else {
            if (used != pairs.length) pairs = Arrays.copyOf(pairs,used);
            var fresh = HashMap.<K,V>newHashMap(used/2);
            for (int i=0; i<used; i+=2) fresh.put((K)pairs[i],(V)pairs[i+1]);
            // CullTask consumes entries read-only. Keep raw HashMap iteration
            // to avoid allocating a wrapper per entry on every worker pass.
            index = fresh;
            rebuilt++;
        }
        sealed = true;
    }

    @Override public Set<Entry<K,V>> entrySet() { seal(); return index.entrySet(); }
    @Override public int size() { seal(); return index.size(); }
    @Override public V get(Object key) { seal(); return index.get(key); }
}
