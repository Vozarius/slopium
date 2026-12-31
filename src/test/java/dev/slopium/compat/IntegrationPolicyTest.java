package dev.slopium.compat;

import dev.slopium.compat.IntegrationPolicy.Module;
import dev.slopium.compat.IntegrationPolicy.Terrain;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IntegrationPolicyTest {
    @Test void newRecordsNeverReachLegacyVertexDecoder() {
        assertEquals(Terrain.WALL_AND_MESH, IntegrationPolicy.terrain("3.3.3"));
        assertEquals(Terrain.WALL_AND_RECORDS, IntegrationPolicy.terrain("3.5.0"));
        assertEquals(Terrain.OFF, IntegrationPolicy.terrain("3.5.1"));
        assertEquals(Terrain.OFF, IntegrationPolicy.terrain(null));
    }

    @Test void noMapReplacementInListBasedCulling() {
        assertTrue(IntegrationPolicy.snapshot("1.10.5"));
        assertFalse(IntegrationPolicy.snapshot("1.12.3"));
        assertFalse(IntegrationPolicy.snapshot(null));
    }

    @Test void unsupportedIntegrationsFailIndependently() {
        for (Module module : Module.values()) {
            assertFalse(module.accepts(null));
            assertFalse(module.accepts("future"));
        }
        assertTrue(Module.LIGHTS.accepts("1.0.9"));
        assertTrue(Module.SABLE_COLUMNS.accepts("2.0.7"));
        assertTrue(Module.WORLD_MAP.accepts("1.47.0"));
        assertFalse(Module.WORLD_MAP.accepts("1.47.0-experimental"));
    }

    @Test void noEntityCullingClassesAreNeededForLoadingTheAdapter() {
        assertFalse(EntityVisibility.available());
        assertFalse(EntityVisibility.hidden(new Object(), new Object()));
    }
}
