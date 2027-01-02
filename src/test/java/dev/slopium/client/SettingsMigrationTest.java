package dev.slopium.client;

import com.google.gson.Gson;
import dev.slopium.framegen.FrameGenerationMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SettingsMigrationTest {
    @TempDir Path directory;

    @Test void indexedCityTrialSwitchesOnceAndRespectsOptOut() throws Exception {
        var path=directory.resolve("slopium.json");
        var old=SlopiumConfig.defaults();
        old.settingsRevision=37;
        old.wakeQueue=false;
        old.createTickInterval=20;
        old.createTickDistance=4;
        old.cityCadence=true;
        var gson=new Gson();
        Files.writeString(path,gson.toJson(old));
        var loaded=SlopiumConfig.load(path);
        assertTrue(loaded.roomSections && loaded.wakeQueue);
        loaded.wakeQueue=false;
        Files.writeString(path,gson.toJson(loaded));
        assertFalse(SlopiumConfig.load(path).wakeQueue);
        old.linearTicks=false;
        var other=directory.resolve("early.json");
        Files.writeString(other,gson.toJson(old));
        assertFalse(SlopiumConfig.load(other).wakeQueue);
    }

    @Test void migrateOnlyPreviousTrialValueAndKeepUserSettings() throws Exception {
        Path path = directory.resolve("slopium.json");
        String old = """
            {"preset":"CUSTOM","presetRevision":36,"throttleCreateVisuals":true,"createVisualBudgetUs":100,
             "processedBlockMode":"BLACKLIST","processedBlockIds":["create:chain_conveyor"],"frameGenerationMode":"FSR",
             "particlesPerTick":16,"particleRange":true,"particleRenderDistance":60,"createTickDistance":11}
            """;
        Files.writeString(path,old);
        var c = SlopiumConfig.load(path);
        assertEquals(old, Files.readString(SlopiumConfig.betaBackup(path)));
        assertEquals(SlopiumConfig.ANIMATION_US,c.createVisualBudgetUs);
        assertEquals(FrameGenerationMode.FSR,c.frameGenerationMode);
        assertEquals("create:chain_conveyor",c.processedBlockIds.getFirst());
        assertEquals(16,c.particlesPerTick);
        assertEquals(11,c.createTickDistance);
        assertTrue(c.particleRange);
        assertEquals(60,c.particleRenderDistance);
        assertFalse(Files.readString(path).contains("preset"));
        c.createVisualBudgetUs = 100;
        Files.writeString(path,new com.google.gson.Gson().toJson(c));
        assertEquals(100, SlopiumConfig.load(path).createVisualBudgetUs);
        assertEquals(old, Files.readString(SlopiumConfig.betaBackup(path)));
    }

    @Test void explicitDisableAndPreexistingBackupsAreRespected() throws Exception {
        Path path = directory.resolve("slopium.json");
        Files.writeString(path,"{\"enabled\":false}");
        assertFalse(SlopiumConfig.load(path).enabled);
        assertFalse(Files.exists(SlopiumConfig.betaBackup(path)));
        Files.writeString(path,"{}");
        Files.writeString(SlopiumConfig.betaBackup(path),"keep");
        assertEquals(0,SlopiumConfig.load(path).settingsRevision);
        assertEquals("keep", Files.readString(SlopiumConfig.betaBackup(path)));
        assertEquals("{}", Files.readString(path));
    }

    @Test void migrateDuplicateIntervalsWithoutWritingOldToggles() throws Exception {
        Path path=directory.resolve("slopium.json");
        Files.writeString(path,"""
            {"throttleFlywheelDistance":true,"flywheelFullRateDistance":24,"flywheelFrameInterval":7,
            "disableEntityShadows":true,"throttleCreateVisuals":true,"createVisualDistance":16,"createVisualInterval":5}
            """);
        var c=SlopiumConfig.load(path);
        assertTrue(c.throttleCreateVisuals);
        assertEquals(16,c.createVisualDistance);
        assertEquals(7,c.createVisualInterval);
        String saved=Files.readString(path);
        for(String key:java.util.List.of("throttleFlywheelDistance","flywheelFrameInterval","flywheelFullRateDistance","disableEntityShadows"))
            assertFalse(saved.contains(key));
    }

    @Test void directDefaultsAndOldConflicts() throws Exception {
        Path path = directory.resolve("slopium.json");
        var c = SlopiumConfig.load(path);
        assertTrue(c.distanceCreateTicks && c.tickerBank && c.linearTicks && c.batchCreateTicks && c.panelLod && c.diagnostics);
        assertTrue(c.particleBudget && c.cacheParticleLight && c.occludeParticles);
        assertEquals(FrameGenerationMode.OFF,c.frameGenerationMode);
        assertEquals(SlopiumConfig.ANIMATION_US,c.createVisualBudgetUs);
        Files.writeString(path,"""
            {"occludeCreateTicks":true,"throttleHiddenCreate":true,"distanceCreateTicks":true,
             "visibleSections":true,"freezeCreateClientTicks":true,"pauseXaeroBenchmark":true}
            """);
        c=SlopiumConfig.load(path);
        assertTrue(c.occludeCreateTicks);
        assertFalse(c.freezeCreateClientTicks || c.throttleHiddenCreate || c.distanceCreateTicks);
        assertFalse(c.visibleSections || c.pauseXaeroBenchmark);
    }
}
