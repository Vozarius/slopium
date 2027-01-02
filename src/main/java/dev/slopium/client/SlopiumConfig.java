package dev.slopium.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class SlopiumConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile SlopiumConfig instance;
    static final int REVISION = 44;
    public int settingsRevision;
    static final int ANIMATION_US = 250;
    public volatile boolean distantGeometry = true;
    public boolean groupBounds;
    public boolean linearTicks;
    public volatile boolean emptyChains=true;
    public volatile boolean roomSections=true;
    public volatile boolean terrainScreen=true;
    public volatile boolean ssrdShortcut=true;
    public boolean wakeQueue;
    public volatile boolean enabled = true;
    public volatile boolean nvidiumTerrain = true;
    public volatile dev.slopium.framegen.FrameGenerationMode frameGenerationMode = dev.slopium.framegen.FrameGenerationMode.OFF;
    public int frameGenerationTargetFps = 0;
    public int frameGenerationInputFps = 0;
    public int frameGenerationMultiplier = 2;
    public boolean frameGenerationMarkFrames = false;
    public boolean frameGenerationCounter = true;
    public boolean frameGenerationFastPath = false;
    public boolean frameGenerationParallel = false;
    public boolean frameGenerationLowLatency = true;
    public boolean frameGenerationAmortize = false;
    public int frameGenerationGridStep = 4;
    public int frameGenerationFlowCell = 8;
    public int frameGenerationRefinement = 1;
    public boolean frameGenerationProtect = true;
    public int frameGenerationSearchPixels = 16;
    public int frameGenerationRejectionPixels = 4;
    public boolean frameGenerationFsrDebug = false;
    public volatile boolean cameraCulling = false;
    public volatile boolean visibleSections = false;
    public int minimumSections = 2;
    public volatile boolean sectionsAnyBlock = false;
    public dev.slopium.visibility.BlockSelectionMode processedBlockMode = dev.slopium.visibility.BlockSelectionMode.ALL;
    public java.util.List<String> processedBlockIds = new java.util.ArrayList<>();
    public volatile boolean gpuGlassCulling = false;
    public volatile boolean indexedLighting = true;
    public volatile boolean lightQueryCache = true;
    public volatile boolean createLight = true;
    public volatile boolean sableLight = true;
    public volatile boolean cullBreakingOverlays = true;
    public volatile boolean limitBreakingOverlays = false;
    public volatile boolean limitMeshWorkers = false;
    // Experimental: changing tick cadence can affect third-party client behaviours.
    public boolean throttleHiddenCreate = false;
    public int hiddenTickInterval = 4;
    public int protectedDistance = 24;
    public int hiddenGraceTicks = 20;
    public boolean diagnostics = false;
    // Diagnostic visual cuts, deliberately opt-in.
    public volatile boolean disableBlockEntityRendering = false;
    public volatile boolean disableFlywheelRendering = false;
    public volatile boolean disableParticles = false;
    public volatile boolean disableAmbientEffects = false;
    public volatile boolean freezeCreateClientTicks = false;
    public volatile boolean itemStackLod = false;
    public int itemLodDistance = 16;
    public volatile boolean limitItemRendering = false;
    public int itemRenderDistance = 64;
    public volatile boolean limitBlockEntityRendering = false;
    public int blockEntityRenderDistance = 64;
    public volatile boolean budgetXaeroWriter;
    public volatile boolean pauseXaeroBenchmark = false;
    public volatile boolean itemImpostors = false;
    public int itemImpostorDistance = 24;
    public volatile boolean throttleCreateVisuals = false;
    public volatile int createVisualDistance = 24;
    public volatile int createVisualInterval = 3;
    public volatile int createVisualBudgetUs = 0;
    public volatile boolean tickerBank = false;
    public volatile boolean particleBudget = false;
    public volatile int particlesPerTick = 128;
    public volatile boolean disableTextureInterpolation = false;

    public volatile boolean cacheParticleSpace = true;
    public volatile boolean cacheParticleLight = false;
    public volatile boolean cullDistantBlockSounds = false;
    public volatile boolean particleRange = false;
    public int particleRenderDistance = 64;
    public volatile boolean factoryConnectionRange = false;
    public volatile boolean panelLod;
    public volatile boolean batchCreateTicks;
    public int factoryConnectionDistance = 24;
    public volatile boolean factoryBulbRange = false;
    public int factoryBulbDistance = 32;
    public volatile boolean distanceCreateTicks = false;
    public int createTickDistance = 32;
    public boolean cityCadence;
    public boolean spatialCulling;
    public int createTickInterval = 4;

    public volatile boolean occludeParticles = false;
    // Retain the alpha.8 JSON key; true now selects all block shapes, not only full glass cubes.
    public volatile boolean opaqueGlassParticles = false;
    public volatile boolean createRenderAnyBlock = false;
    public volatile boolean flywheelAnyBlock = false;
    public volatile boolean animationAnyBlock = false;
    public volatile boolean tickAnyBlock = false;
    public volatile boolean factoryItemRange = false;
    public int factoryItemDistance = 24;
    public volatile boolean occludeCreateRendering = false;
    public volatile boolean occludeCreateTicks = false;
    public volatile boolean occludeFlywheel = false;
    public volatile boolean occludeCreateAnimations = false;
    public volatile boolean freezeCreateAnimations = false;
    public volatile boolean hideAllCreateModels = false;
    public volatile boolean hideFactoryConnections = false;

    /** Opt-in factory settings. Changes client tick cadence and particle density. */
    public void applyFactoryProfile() {
        enabled = true;
        frameGenerationMode = dev.slopium.framegen.FrameGenerationMode.OFF;
        disableBlockEntityRendering = disableFlywheelRendering = disableParticles = false;
        freezeCreateAnimations = hideAllCreateModels = false;
        cameraCulling = occludeCreateRendering = occludeFlywheel = true;
        createRenderAnyBlock = flywheelAnyBlock = false;
        throttleCreateVisuals = true;
        createVisualDistance = 16;
        createVisualInterval = 4;
        distanceCreateTicks = true;
        freezeCreateClientTicks = throttleHiddenCreate = occludeCreateTicks = tickAnyBlock = false;
        batchCreateTicks = panelLod = budgetXaeroWriter = spatialCulling = cityCadence = false;
        createTickDistance = 8;
        createTickInterval = 5;
        cacheParticleLight = particleBudget = true;
        cullDistantBlockSounds = true;
        cullBreakingOverlays = limitBreakingOverlays = true;
        particlesPerTick = 48;
        disableTextureInterpolation = true;
        limitMeshWorkers = true;
        hideFactoryConnections = false;
    }

    public void applyCityProfile() {
        enabled = distanceCreateTicks = cityCadence = true;
        freezeCreateClientTicks = throttleHiddenCreate = occludeCreateTicks = false;
        frameGenerationMode = dev.slopium.framegen.FrameGenerationMode.OFF;
        createTickDistance = 4;
        createTickInterval = 20;
        budgetXaeroWriter = true;
        // The extra depth pass otherwise redraws solid, cutout and translucent terrain.
        visibleSections = gpuGlassCulling = false;
        factoryConnectionRange = factoryItemRange = factoryBulbRange = true;
        // Optional: dense offscreen cells only. A mostly visible wall costs more tests than it saves.
        limitMeshWorkers = true;
        batchCreateTicks = panelLod = true;
        factoryConnectionDistance = 8;
        factoryItemDistance = 14;
        factoryBulbDistance = Math.min(factoryBulbDistance, 8);
        limitBlockEntityRendering = true;
        blockEntityRenderDistance = Math.min(blockEntityRenderDistance, 18);
        throttleCreateVisuals = true;
        createVisualDistance = Math.min(createVisualDistance, 16);
        createVisualInterval = Math.max(createVisualInterval, 6);
        cullDistantBlockSounds = true;
    }

    /** Initial bindings and Sodium's Reset use the same values. */
    static SlopiumConfig defaults() {
        var next = new SlopiumConfig();
        next.applyCityProfile();
        next.cameraCulling = next.occludeCreateRendering = next.occludeFlywheel = true;
        next.occludeCreateAnimations = next.animationAnyBlock = true;
        next.createRenderAnyBlock = next.flywheelAnyBlock = true;
        next.occludeParticles = next.cacheParticleLight = next.particleBudget = true;
        next.particlesPerTick = 48;
        next.createVisualInterval = 10;
        next.createVisualBudgetUs = ANIMATION_US;
        next.wakeQueue = next.linearTicks = next.tickerBank = next.groupBounds = true;
        next.diagnostics = true;
        next.settingsRevision = REVISION;
        return next;
    }

    public static SlopiumConfig get() {
        if (instance == null) {
            synchronized (SlopiumConfig.class) {
                if (instance == null) instance = load();
            }
        }
        return instance;
    }

    static Path path() { return FMLPaths.CONFIGDIR.get().resolve("slopium.json"); }

    private static SlopiumConfig load() {
        return load(path());
    }

    static Path betaBackup(Path file) {
        return file.resolveSibling("slopium.before-beta-" + REVISION + ".json");
    }

    static SlopiumConfig load(Path file) {
        boolean existing = Files.isRegularFile(file);
        SlopiumConfig current = defaults();
        int oldRevision = 0;
        if (existing) {
            try (var reader = Files.newBufferedReader(file)) {
                var json = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
                current = GSON.fromJson(json, SlopiumConfig.class);
                oldRevision = json.has("presetRevision") ? json.get("presetRevision").getAsInt() : 0;
                // Read the obsolete duplicate controls once, never save them or change vanilla options.
                if (json.has("throttleFlywheelDistance") && json.get("throttleFlywheelDistance").getAsBoolean()) {
                    int radius=json.has("flywheelFullRateDistance") ? json.get("flywheelFullRateDistance").getAsInt() : 32;
                    int interval=json.has("flywheelFrameInterval") ? json.get("flywheelFrameInterval").getAsInt() : 3;
                    current.createVisualDistance=current.throttleCreateVisuals ? Math.min(current.createVisualDistance,radius) : radius;
                    current.createVisualInterval=current.throttleCreateVisuals ? Math.max(current.createVisualInterval,interval) : interval;
                    current.throttleCreateVisuals=true;
                }
                current.validate();
            } catch (Exception e) {
                LogUtils.getLogger().error("Slopium cannot read {}; leaving file intact", file, e);
                return new SlopiumConfig();
            }
            if (current.settingsRevision >= REVISION || !current.enabled) return current;
        }
        try {
            if (existing) Files.copy(file, betaBackup(file));
            var next = GSON.fromJson(GSON.toJson(current), SlopiumConfig.class);
            // Change only the previous trial value. Preserve manually set
            // distances, filters, particle limits, disabled modes and FG.
            if (oldRevision == 36 && next.throttleCreateVisuals && next.createVisualBudgetUs == 100)
                next.createVisualBudgetUs = ANIMATION_US;
            // Upgrade the previous indexed city defaults once. Explicitly
            // disabled ticks, non-city cadences and non-indexed modes stay put.
            if (existing && next.settingsRevision==37 && next.tickerBank && next.linearTicks
                    && next.batchCreateTicks && next.distanceCreateTicks && next.cityCadence
                    && next.createTickInterval==20 && next.createTickDistance==4)
                next.wakeQueue=true;
            next.settingsRevision = REVISION;
            next.saveChecked(file);
            return next;
        } catch (IOException ex) {
            LogUtils.getLogger().warn("Slopium retained settings because migration failed", ex);
            return current;
        }
    }

    public void save() {
        try {
            saveChecked();
        } catch (IOException e) {
            LogUtils.getLogger().error("Slopium cannot save configuration", e);
        }
    }

    void saveChecked() throws IOException {
        saveChecked(path());
    }

    private void saveChecked(Path target) throws IOException {
        validate();
        Path temporary = target.resolveSibling("slopium.json.tmp");
        Files.createDirectories(target.getParent());
        Files.writeString(temporary, GSON.toJson(this));
        try {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void validate() {
        // Old JSON could have several competing tick modes. Keep the
        // effective priority of CreateTickControl and expose one choice.
        // Full tick freeze and pausing Xaero measurements are analyzer-only.
        freezeCreateClientTicks = pauseXaeroBenchmark = false;
        if (occludeCreateTicks) distanceCreateTicks = false;
        if (occludeCreateTicks || distanceCreateTicks) throttleHiddenCreate = false;
        if (!occludeCreateTicks) tickAnyBlock = false;
        if (tickerBank) batchCreateTicks = true;
        if (!gpuGlassCulling) visibleSections = false;
        if (hideFactoryConnections) factoryConnectionRange = false;
        if (disableBlockEntityRendering) limitBlockEntityRendering = false;
        minimumSections=Math.max(0,minimumSections);
        if(processedBlockMode==null)processedBlockMode=dev.slopium.visibility.BlockSelectionMode.ALL;
        if(processedBlockIds==null)processedBlockIds=new java.util.ArrayList<>();
        processedBlockIds.removeIf(java.util.Objects::isNull);
        if(frameGenerationMode==null)frameGenerationMode=dev.slopium.framegen.FrameGenerationMode.OFF;
        frameGenerationTargetFps=Math.clamp(frameGenerationTargetFps,0,240);
        frameGenerationInputFps=Math.clamp(frameGenerationInputFps,0,240);
        frameGenerationMultiplier=Math.clamp(frameGenerationMultiplier,2,32);
        frameGenerationGridStep=Math.clamp(frameGenerationGridStep,1,16);
        frameGenerationFlowCell=Math.clamp(frameGenerationFlowCell,1,16);
        frameGenerationSearchPixels=Math.clamp(frameGenerationSearchPixels,4,128);
        frameGenerationRefinement=Math.clamp(frameGenerationRefinement,0,4);
        frameGenerationRejectionPixels=Math.clamp(frameGenerationRejectionPixels,1,16);
        factoryItemDistance = Math.clamp(factoryItemDistance, 0, 512);
        particleRenderDistance = Math.clamp(particleRenderDistance, 0, 512);
        factoryConnectionDistance = Math.clamp(factoryConnectionDistance, 0, 512);
        factoryBulbDistance = Math.clamp(factoryBulbDistance, 0, 512);
        createTickDistance = Math.clamp(createTickDistance, 0, 512);
        createTickInterval = Math.clamp(createTickInterval, 2, 20);
        itemImpostorDistance = Math.clamp(itemImpostorDistance, 0, 512);
        createVisualDistance = Math.clamp(createVisualDistance, 0, 512);
        createVisualBudgetUs = Math.clamp(createVisualBudgetUs,0,5000);
        createVisualInterval = Math.clamp(createVisualInterval, 2, 10);
        particlesPerTick = Math.clamp(particlesPerTick, 0, 1024);
        itemLodDistance = Math.clamp(itemLodDistance, 0, 512);
        itemRenderDistance = Math.clamp(itemRenderDistance, 0, 512);
        blockEntityRenderDistance = Math.clamp(blockEntityRenderDistance, 0, 512);
        hiddenTickInterval = Math.clamp(hiddenTickInterval, 2, 10);
        protectedDistance = Math.clamp(protectedDistance, 16, 64);
        hiddenGraceTicks = Math.clamp(hiddenGraceTicks, 10, 100);
    }
}

