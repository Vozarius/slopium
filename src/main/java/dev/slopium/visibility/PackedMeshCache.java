package dev.slopium.visibility;

import java.nio.ByteBuffer;
import java.util.LinkedHashMap;

/** Render-thread only. Keys are independent tokens, never meshes or native pointers. */
public final class PackedMeshCache {
    public static final PackedMeshCache INSTANCE = new PackedMeshCache(32 * 1024 * 1024);
    private record Entry(ByteBuffer source, byte[] packed) {
        int bytes() { return source.capacity() + packed.length; }
    }
    private final LinkedHashMap<Object,Entry> entries = new LinkedHashMap<>(256, .75f, true);
    private final int budget;
    private int used;
    public long hits, misses, reusedBytes, hitNanos, missNanos;

    PackedMeshCache(int budget) { this.budget = budget; }

    public boolean copy(Object key, ByteBuffer source, ByteBuffer output) {
        Entry old = entries.get(key);
        if (old == null || old.packed.length != output.remaining() || !old.source.equals(source)) return false;
        output.put(old.packed);
        reusedBytes += old.packed.length;
        hits++;
        return true;
    }

    public void remember(Object key, ByteBuffer source, ByteBuffer output) {
        misses++;
        int bytes = source.remaining() + output.remaining();
        if (bytes > budget) return;
        var old = entries.remove(key);
        if (old != null) used -= old.bytes();
        while (used + bytes > budget || entries.size() >= 8192) used -= entries.pollFirstEntry().getValue().bytes();
        ByteBuffer snapshot = ByteBuffer.allocate(source.remaining());
        snapshot.put(source).flip();
        byte[] packed = new byte[output.remaining()];
        output.get(packed);
        entries.put(key, new Entry(snapshot,packed));
        used += bytes;
    }

    public void clear() {
        entries.clear();
        used = 0;
    }
}
