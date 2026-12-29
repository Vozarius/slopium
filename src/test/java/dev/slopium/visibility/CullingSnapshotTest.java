package dev.slopium.visibility;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CullingSnapshotTest {
    @Test void reusedIndexDoesNotLeakChangedContentAcrossPublications() {
        var input = new LinkedHashMap<Integer,Object>();
        for (int i=0;i<2000;i++) input.put(i,new Object());
        var first = new CullingSnapshot<Integer,Object>(null);
        first.putAll(input);
        first.seal();
        var same = new CullingSnapshot<>(first);
        same.putAll(input);
        assertSame(first.entrySet(),same.entrySet());
        var old = input.put(1024,new Object());
        var changed = new CullingSnapshot<>(same);
        changed.putAll(input);
        changed.seal();
        assertSame(old,first.get(1024));
        assertSame(old,same.get(1024));
        assertSame(input.get(1024),changed.get(1024));
        input.clear();
        assertEquals(2000,changed.size());
        assertThrows(IllegalStateException.class,()->same.putAll(input));
    }

    @Test void growthShrinkageDuplicatesAndEmptyChunksMatchPutAll() {
        CullingSnapshot<Integer,Integer> last = null;
        var rng = new Random(7);
        for (int round=0; round<100; round++) {
            var next = new CullingSnapshot<>(last);
            var expected = new LinkedHashMap<Integer,Integer>();
            for(int chunk=0;chunk<round%9;chunk++) {
                Map<Integer,Integer> part = new LinkedHashMap<>();
                for(int i=0;i<chunk*20;i++) part.put(rng.nextInt(256),rng.nextInt());
                expected.putAll(part);
                next.putAll(part);
            }
            next.seal();
            assertEquals(expected,next);
            last = next;
        }
    }

    @Test void equalValuesWithNewIdentityRequireNewIndex() {
        var first = new CullingSnapshot<Integer,String>(null);
        first.putAll(Map.of(1,"a"));
        first.seal();
        var other = new CullingSnapshot<>(first);
        String copy = new String("a");
        other.putAll(Map.of(1,copy));
        assertSame(copy,other.get(1));
    }
}
