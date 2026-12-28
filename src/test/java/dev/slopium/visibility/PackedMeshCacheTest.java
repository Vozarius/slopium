package dev.slopium.visibility;

import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PackedMeshCacheTest {
    @Test void exactBytesOnlyAndSnapshotsOwnTheirData() {
        var cache = new PackedMeshCache(32);
        var key = new Object();
        var input = ByteBuffer.allocateDirect(8).putLong(0,1234L);
        var output = ByteBuffer.allocateDirect(12).putLong(0,5678L);
        cache.remember(key,input.duplicate(),output.duplicate());
        input.put(7,(byte)33);
        output.putLong(0,0);
        assertFalse(cache.copy(key,input,output));
        assertEquals(0,output.position());
        input.putLong(0,1234L);
        assertFalse(cache.copy(key,input,ByteBuffer.allocate(9)));
        assertFalse(cache.copy(new Object(),input,output));
        assertTrue(cache.copy(key,input,output));
        assertEquals(5678L,output.getLong(0));
        cache.clear();
        assertFalse(cache.copy(key,input,output.clear()));
    }

    @Test void changedMeshReplacesOldDataAndPreservesNeighbourVertices() {
        var cache = new PackedMeshCache(32);
        var key = new Object();
        var src = ByteBuffer.allocateDirect(8).putLong(0, 0x1122334455667788L);
        var packed = ByteBuffer.allocateDirect(12).putLong(0, 1);
        cache.remember(key, src.duplicate(), packed.duplicate());
        src.put(0, (byte)0x55);
        var pool = ByteBuffer.allocateDirect(20).putInt(0, 25).putInt(16, 75);
        var dest = pool.slice(4, 12);
        assertFalse(cache.copy(key, src, dest));
        packed.putLong(0, 2);
        cache.remember(key, src.duplicate(), packed.duplicate());
        assertTrue(cache.copy(key, src, dest));
        assertEquals(2L, pool.getLong(4));
        assertEquals(25, pool.getInt(0));
        assertEquals(75, pool.getInt(16));
        src.put(0, (byte)0x11);
        assertFalse(cache.copy(key, src, dest.clear()));
    }

    @Test void boundsAndEviction() {
        var cache = new PackedMeshCache(12);
        var in = ByteBuffer.allocate(3);
        var out = ByteBuffer.allocate(3);
        var k = new Object();
        var other = new Object();
        cache.remember(k,in.duplicate(),out.duplicate());
        cache.remember(other,in.duplicate(),out.duplicate());
        assertTrue(cache.copy(k,in,out.duplicate()));
        cache.remember(new Object(),in.duplicate(),out.duplicate());
        assertFalse(cache.copy(other,in,out.duplicate()));
        assertTrue(cache.copy(k,in,out.duplicate()));
        cache.remember(other,ByteBuffer.allocate(10),out.duplicate());
        assertFalse(cache.copy(other,ByteBuffer.allocate(10),out.duplicate()));
    }
}
