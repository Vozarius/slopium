package dev.slopium.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class GeometryStreamTest {
    @Test void boundedStorageWithVanillaFallback() {
        for (int size : new int[]{-1,0,1023,1048577,Integer.MAX_VALUE})
            assertEquals(-1, GeometryStream.bucket(size));
        assertEquals(0, GeometryStream.bucket(1024));
        assertEquals(0, GeometryStream.bucket(65536));
        assertEquals(1, GeometryStream.bucket(65537));
        assertEquals(1, GeometryStream.bucket(1048576));
    }
}
