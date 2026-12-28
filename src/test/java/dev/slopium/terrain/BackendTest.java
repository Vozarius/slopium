package dev.slopium.terrain;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
class BackendTest {
    @Test void allFourCutoffsSurviveWithAndWithoutMipping() {
        for(int cutoff=0;cutoff<4;cutoff++) for(int mip=0;mip<2;mip++)
            assertEquals(4*mip+cutoff,dev.slopium.terrain.sodiumCompat.MeshSegments.flags(2*cutoff+mip));
    }
    @Test void fallbackForEachMissingExtension(){for(var key:BackendChoice.REQUIRED){var set=new HashSet<>(BackendChoice.REQUIRED);set.remove(key);assertFalse(BackendChoice.supports(true,set),key);}assertFalse(BackendChoice.supports(false,BackendChoice.REQUIRED));assertTrue(BackendChoice.supports(true,BackendChoice.REQUIRED));}
    @Test void modeAndCompatibility(){assertEquals("NV",BackendChoice.select(true,false,true,false));assertNotEquals("NV",BackendChoice.select(false,false,true,false));assertNotEquals("NV",BackendChoice.select(true,true,true,false));assertNotEquals("NV",BackendChoice.select(true,false,true,true));}
    @Test void incompatibleModesHaveDistinctFallbackReasons(){
        assertNull(BackendChoice.incompatibleReason(false,false,false,false));
        assertEquals("glass section-culling policy",BackendChoice.incompatibleReason(true,false,false,false));
        assertEquals("shader pipeline",BackendChoice.incompatibleReason(false,true,false,false));
        assertEquals("extended terrain vertex format",BackendChoice.incompatibleReason(false,false,true,false));
        assertEquals("Fabulous graphics",BackendChoice.incompatibleReason(false,false,false,true));
    }
    @Test void meshRangesRespectPhysicalOrder(){var r=dev.slopium.terrain.sodiumCompat.MeshSegments.decode(new int[]{8,6,4,2,12,0});assertEquals(0,r[6].vertexStart());assertEquals(8,r[2].vertexStart());assertEquals(12,r[0].vertexStart());assertNull(r[1]);}
    @Test void invalidMeshCannotBeUploaded(){assertThrows(IllegalArgumentException.class,()->dev.slopium.terrain.sodiumCompat.MeshSegments.decode(new int[]{3,0}));assertThrows(IllegalArgumentException.class,()->dev.slopium.terrain.sodiumCompat.MeshSegments.decode(new int[]{4,2,4,2}));}
    @Test void meshSizeMustFitTheQuadEncodingWithoutOverflow(){
        assertTrue(dev.slopium.terrain.sodiumCompat.MeshSegments.supportsGeometryBytes(65535L*64));
        assertFalse(dev.slopium.terrain.sodiumCompat.MeshSegments.supportsGeometryBytes(65536L*64));
        assertFalse(dev.slopium.terrain.sodiumCompat.MeshSegments.supportsGeometryBytes(63));
        assertFalse(dev.slopium.terrain.sodiumCompat.MeshSegments.supportsGeometryBytes((1L<<32)+64));
    }
    @Test void overhangingModelsKeepAllFacingGroups(){
        short[] counts={2,3,4,5,6,7,8,9};
        dev.slopium.terrain.sodiumCompat.MeshSegments.preserveOverhangingFaces(counts,true);
        assertArrayEquals(new short[]{0,0,0,0,0,0,35,9},counts);
        short[] normal={2,3,4,5,6,7,8,9};
        dev.slopium.terrain.sodiumCompat.MeshSegments.preserveOverhangingFaces(normal,false);
        assertArrayEquals(new short[]{2,3,4,5,6,7,8,9},normal);
    }
}
