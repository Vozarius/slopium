package dev.slopium.client;

import dev.slopium.compat.IntegrationPolicy.Module;

import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.StorageEventHandler;
import net.caffeinemc.mods.sodium.api.config.option.OptionImpact;
import net.caffeinemc.mods.sodium.api.config.structure.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;
import java.util.function.Supplier;
import dev.slopium.framegen.FrameGenerationMode;

public final class SlopiumOptions implements ConfigEntryPoint {
    private final StorageEventHandler storage = Slopium::applyOptions;

    @Override public void registerConfigLate(ConfigBuilder builder) {
        SlopiumConfig c = SlopiumConfig.get();
        var defaults = SlopiumConfig.defaults();
        boolean shaderLoader = Slopium.loaded("iris") || Slopium.loaded("oculus");
        boolean create = Slopium.loaded("create");
        boolean dh = dev.slopium.visibility.DistantWall.supported();
        boolean lights = Slopium.supports(Module.LIGHTS);
        boolean createLight = lights && Slopium.supports(Module.CREATE_LIGHTS);
        boolean sableLight = createLight && Slopium.loaded("sable") && classPresent("top.leonx.dynlight.sodium.sable.SableDynLightSource");

        var mod = builder.registerOwnModOptions()
            .setVersion(net.neoforged.fml.ModList.get().getModContainerById("slopium").orElseThrow().getModInfo().getVersion().toString())
            .setNonTintedIcon(id("textures/gui/logo.png"))
            .setColorTheme(builder.createColorTheme().setBaseThemeRGB(0x72c7a6));

        // Omit integrations that cannot run with this mod set. Keep dependent
        // controls visible when the player can enable them on the same screen.
        var main = builder.createOptionGroup().setName(text("group.general"))
            .addOption(bool(builder,"enabled",v->c.enabled=v,()->c.enabled,defaults.enabled,true))
            .addOption(bool(builder,"camera_culling",v->c.cameraCulling=v,()->c.cameraCulling,defaults.cameraCulling,true))
            .addOption(bool(builder,"limit_mesh_workers",v->c.limitMeshWorkers=v,()->c.limitMeshWorkers,defaults.limitMeshWorkers,true));
        if (create || dh) main.addOption(bool(builder,"room_sections",v->c.roomSections=v,()->c.roomSections,defaults.roomSections,true));
        if (create) main.addOption(bool(builder,"spatial_culling",v->c.spatialCulling=v,()->c.spatialCulling,defaults.spatialCulling,true));
        if (Slopium.supports(Module.BOBS) && Slopium.supports(Module.TRACKS))
            main.addOption(bool(builder,"empty_chains",v->c.emptyChains=v,()->c.emptyChains,defaults.emptyChains,true));
        if (Slopium.supports(Module.SSRD))
            main.addOption(bool(builder,"ssrd_shortcut",v->c.ssrdShortcut=v,()->c.ssrdShortcut,defaults.ssrdShortcut,true));
        if (dh) main.addOption(bool(builder,"distant_geometry",v->c.distantGeometry=v,()->c.distantGeometry,defaults.distantGeometry,true));
        if (dh && dev.slopium.visibility.DistantWall.backend()==dev.slopium.compat.IntegrationPolicy.Terrain.WALL_AND_RECORDS)
            main.addOption(bool(builder,"terrain_screen",v->c.terrainScreen=v,()->c.terrainScreen,defaults.terrainScreen,true));
        if (Slopium.supports(Module.WORLD_MAP))
            main.addOption(bool(builder,"budget_xaero_writer",v->c.budgetXaeroWriter=v,()->c.budgetXaeroWriter,defaults.budgetXaeroWriter,true));
        if (!shaderLoader && !Slopium.loaded("veil"))
            main.addOption(bool(builder,"nv_terrain",v->c.nvidiumTerrain=v,()->c.nvidiumTerrain,defaults.nvidiumTerrain,true));

        var general = builder.createOptionPage().setName(text(lights ? "page.general" : "page.basic")).addOptionGroup(main);
        if (lights) {
            var lighting = builder.createOptionGroup().setName(text("group.lights"))
                .addOption(bool(builder,"indexed_lighting",v->c.indexedLighting=v,()->c.indexedLighting,defaults.indexedLighting,true))
                .addOption(bool(builder,"light_cache",v->c.lightQueryCache=v,()->c.lightQueryCache,defaults.lightQueryCache,true));
            if (createLight) lighting.addOption(bool(builder,"create_light",v->c.createLight=v,()->c.createLight,defaults.createLight,true));
            if (sableLight) lighting.addOption(bool(builder,"sable_light",v->c.sableLight=v,()->c.sableLight,defaults.sableLight,true));
            general.addOptionGroup(lighting);
        }
        general.addOptionGroup(builder.createOptionGroup().setName(text("group.diagnostics"))
            .addOption(bool(builder,"diagnostics",v->c.diagnostics=v,()->c.diagnostics,defaults.diagnostics,true))
            .addOption(builder.createExternalButtonOption(id("performance_analysis")).setName(text("analysis.title")).setTooltip(text("analysis.tooltip"))
                .setScreenConsumer(parent->net.minecraft.client.Minecraft.getInstance().setScreen(new dev.slopium.benchmark.AnalysisScreen(parent)))));
        if (!shaderLoader) {
            var renderDistance = ResourceLocation.parse("sodium:general.render_distance");
            general.addOptionGroup(builder.createOptionGroup().setName(text("group.sections"))
                .addOption(bool(builder,"gpu_glass_culling",v->c.gpuGlassCulling=v,()->c.gpuGlassCulling,defaults.gpuGlassCulling,true))
                .addOption(bool(builder,"visible_sections",v->c.visibleSections=v,()->c.visibleSections,defaults.visibleSections,true))
                .addOption(integer(builder,"minimum_sections",v->c.minimumSections=v,()->dev.slopium.visibility.SectionVisibility.minimum(),2,0,31,1)
                    .setRangeProvider(state->new net.caffeinemc.mods.sodium.api.config.option.Range(0,Math.max(0,state.readIntOption(renderDistance)-1),1),renderDistance))
                .addOption(mode(builder,"section_obstacles",SectionObstacles.class,v->c.sectionsAnyBlock=v==SectionObstacles.ANY,
                    ()->c.sectionsAnyBlock?SectionObstacles.ANY:SectionObstacles.OPAQUE,SectionObstacles.OPAQUE,true)));
        }
        mod.addPage(general)
            .addPage(builder.createOptionPage().setName(text("page.particles"))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.particle_visibility"))
                    .addOption(wall(builder, "particle_visibility", v -> c.occludeParticles = v, () -> c.occludeParticles, v -> c.opaqueGlassParticles = v, () -> c.opaqueGlassParticles, v -> c.disableParticles = v, () -> c.disableParticles, true))
                    .addOption(bool(builder, "particle_range", v -> c.particleRange = v, () -> c.particleRange, defaults.particleRange, true))
                    .addOption(integer(builder, "particle_render_distance", v -> c.particleRenderDistance = v, () -> c.particleRenderDistance, defaults.particleRenderDistance, 0, 512, 1)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.particle_cost"))
                    .addOption(bool(builder, "particle_space", v -> c.cacheParticleSpace = v, () -> c.cacheParticleSpace, defaults.cacheParticleSpace, true))
                    .addOption(bool(builder, "particle_light_cache", v -> c.cacheParticleLight = v, () -> c.cacheParticleLight, defaults.cacheParticleLight, true))
                    .addOption(bool(builder, "particle_budget", v -> c.particleBudget = v, () -> c.particleBudget, defaults.particleBudget, true))
                    .addOption(integer(builder, "particles_per_tick", v -> c.particlesPerTick = v, () -> c.particlesPerTick, defaults.particlesPerTick, 0, 1024, 16))));
        if (create || Slopium.loaded("flywheel")) mod.addPage(builder.createOptionPage().setName(text("page.create_render"))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.create_animation"))
                    .addOption(wall(builder, "animation_visibility", v -> c.occludeCreateAnimations = v, () -> c.occludeCreateAnimations, v -> c.animationAnyBlock = v, () -> c.animationAnyBlock, v -> c.freezeCreateAnimations = v, () -> c.freezeCreateAnimations, Slopium.loaded("create") && Slopium.loaded("flywheel")))
                    .addOption(bool(builder, "create_visuals", v -> c.throttleCreateVisuals = v, () -> c.throttleCreateVisuals, defaults.throttleCreateVisuals, Slopium.loaded("create") && Slopium.loaded("flywheel")))
                    .addOption(integer(builder, "create_visual_distance", v -> c.createVisualDistance = v, () -> c.createVisualDistance, defaults.createVisualDistance, 0, 512, 1))
                    .addOption(integer(builder, "create_visual_budget", v -> c.createVisualBudgetUs = v, () -> c.createVisualBudgetUs, defaults.createVisualBudgetUs, 0, 5000, 50))
                    .addOption(integer(builder, "create_visual_interval", v -> c.createVisualInterval = v, () -> c.createVisualInterval, defaults.createVisualInterval, 2, 10, 1)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.processed_blocks"))
                    .addOption(builder.createExternalButtonOption(id("processed_blocks")).setName(text("processed_blocks")).setTooltip(text("processed_blocks.tooltip"))
                        .setScreenConsumer(parent->net.minecraft.client.Minecraft.getInstance().setScreen(new ProcessedBlocksScreen(parent)))))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.create_visibility"))
                    .addOption(wall(builder, "create_visibility", v -> c.occludeCreateRendering = v, () -> c.occludeCreateRendering, v -> c.createRenderAnyBlock = v, () -> c.createRenderAnyBlock, v -> c.hideAllCreateModels = v, () -> c.hideAllCreateModels, Slopium.loaded("create")))
                    .addOption(wall(builder, "flywheel_visibility", v -> c.occludeFlywheel = v, () -> c.occludeFlywheel, v -> c.flywheelAnyBlock = v, () -> c.flywheelAnyBlock, v -> c.disableFlywheelRendering = v, () -> c.disableFlywheelRendering, Slopium.loaded("flywheel")))));
        if (create) mod.addPage(builder.createOptionPage().setName(text("page.factory"))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.factory_items"))
                    .addOption(bool(builder, "factory_items", v -> c.factoryItemRange = v, () -> c.factoryItemRange, defaults.factoryItemRange, Slopium.loaded("create")))
                    .addOption(bool(builder, "panel_lod", v -> c.panelLod = v, () -> c.panelLod, defaults.panelLod, true))
                    .addOption(integer(builder, "factory_item_distance", v -> c.factoryItemDistance = v, () -> c.factoryItemDistance, defaults.factoryItemDistance, 0, 512, 1)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.factory_bulbs"))
                    .addOption(bool(builder, "factory_bulbs", v -> c.factoryBulbRange = v, () -> c.factoryBulbRange, defaults.factoryBulbRange, Slopium.loaded("create")))
                    .addOption(integer(builder, "factory_bulb_distance", v -> c.factoryBulbDistance = v, () -> c.factoryBulbDistance, defaults.factoryBulbDistance, 0, 512, 1)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.factory_connections"))
                    .addOption(mode(builder, "factory_connection_mode", Connections.class, v -> { c.hideFactoryConnections = v == Connections.HIDE; c.factoryConnectionRange = v == Connections.NEAR; }, () -> c.hideFactoryConnections ? Connections.HIDE : c.factoryConnectionRange ? Connections.NEAR : Connections.SHOW, Connections.NEAR, Slopium.loaded("create")))
                    .addOption(integer(builder, "factory_connection_distance", v -> c.factoryConnectionDistance = v, () -> c.factoryConnectionDistance, defaults.factoryConnectionDistance, 0, 512, 1))))
            .addPage(builder.createOptionPage().setName(text("page.create_ticks"))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.tick_mode"))
                    .addOption(mode(builder, "create_tick_mode", TickMode.class, v -> setTickMode(c, v), () -> tickMode(c), tickMode(defaults), Slopium.loaded("create"))))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.tick_parameters"))
                    .addOption(mode(builder, "create_tick_bank", Dispatch.class, v -> setDispatch(c,v),
                        () -> dispatch(c), dispatch(defaults), create))
                    .addOption(bool(builder, "city_cadence", v -> c.cityCadence = v, () -> c.cityCadence, defaults.cityCadence, create))
                    .addOption(integer(builder, "create_tick_distance", v -> c.createTickDistance = v, () -> c.createTickDistance, defaults.createTickDistance, 0, 512, 1))
                    .addOption(integer(builder, "create_tick_interval", v -> c.createTickInterval = v, () -> c.createTickInterval, defaults.createTickInterval, 2, 20, 1))
                    .addOption(integer(builder, "tick_interval", v -> c.hiddenTickInterval = v, () -> c.hiddenTickInterval, defaults.hiddenTickInterval, 2, 10, 1))
                    .addOption(integer(builder, "hidden_grace", v -> c.hiddenGraceTicks = v, () -> c.hiddenGraceTicks, defaults.hiddenGraceTicks, 10, 100, 10))
                    .addOption(integer(builder, "protected_distance", v -> c.protectedDistance = v, () -> c.protectedDistance, defaults.protectedDistance, 16, 64, 4))));
        mod.addPage(builder.createOptionPage().setName(text("page.world"))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.dropped_items"))
                    .addOption(bool(builder, "item_range", v -> c.limitItemRendering = v, () -> c.limitItemRendering, defaults.limitItemRendering, true))
                    .addOption(integer(builder, "item_render_distance", v -> c.itemRenderDistance = v, () -> c.itemRenderDistance, defaults.itemRenderDistance, 0, 512, 1))
                    .addOption(bool(builder, "item_lod", v -> c.itemStackLod = v, () -> c.itemStackLod, defaults.itemStackLod, true))
                    .addOption(integer(builder, "item_lod_distance", v -> c.itemLodDistance = v, () -> c.itemLodDistance, defaults.itemLodDistance, 0, 512, 1))
                    .addOption(bool(builder, "item_impostors", v -> c.itemImpostors = v, () -> c.itemImpostors, defaults.itemImpostors, true))
                    .addOption(integer(builder, "item_impostor_distance", v -> c.itemImpostorDistance = v, () -> c.itemImpostorDistance, defaults.itemImpostorDistance, 0, 512, 1)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.world_detail"))
                    .addOption(bool(builder, "distant_block_sounds", v -> c.cullDistantBlockSounds = v, () -> c.cullDistantBlockSounds, defaults.cullDistantBlockSounds, true))
                    .addOption(bool(builder, "near_cracks", v -> c.limitBreakingOverlays = v, () -> c.limitBreakingOverlays, defaults.limitBreakingOverlays, true))
                    .addOption(bool(builder, "cull_breaking", v -> c.cullBreakingOverlays = v, () -> c.cullBreakingOverlays, defaults.cullBreakingOverlays, true))
                    .addOption(mode(builder, "block_models", BlockModels.class, v -> { c.disableBlockEntityRendering = v == BlockModels.HIDE; c.limitBlockEntityRendering = v == BlockModels.NEAR; }, () -> c.disableBlockEntityRendering ? BlockModels.HIDE : c.limitBlockEntityRendering ? BlockModels.NEAR : BlockModels.SHOW, BlockModels.NEAR, true))
                    .addOption(bool(builder, "group_bounds", v -> c.groupBounds = v, () -> c.groupBounds, defaults.groupBounds, true))
                    .addOption(integer(builder, "be_render_distance", v -> c.blockEntityRenderDistance = v, () -> c.blockEntityRenderDistance, defaults.blockEntityRenderDistance, 0, 512, 1))
                    .addOption(bool(builder, "texture_interpolation", v -> c.disableTextureInterpolation = v, () -> c.disableTextureInterpolation, defaults.disableTextureInterpolation, true))
                    .addOption(bool(builder, "disable_ambient", v -> c.disableAmbientEffects = v, () -> c.disableAmbientEffects, defaults.disableAmbientEffects, true))));
        mod.addPage(builder.createOptionPage().setName(text("page.frame_generation"))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.frame_generation"))
                    .addOption(mode(builder,"frame_generation_mode",FrameGenerationMode.class,v->c.frameGenerationMode=v,()->c.frameGenerationMode,FrameGenerationMode.OFF,true))
                    .addOption(bool(builder,"frame_generation_amortize",v->c.frameGenerationAmortize=v,()->c.frameGenerationAmortize,defaults.frameGenerationAmortize,true))
                    .addOption(integer(builder,"frame_generation_multiplier",v->c.frameGenerationMultiplier=v,()->c.frameGenerationMultiplier,defaults.frameGenerationMultiplier,2,32,1))
                    .addOption(integer(builder,"frame_generation_input",v->c.frameGenerationInputFps=v,()->c.frameGenerationInputFps,defaults.frameGenerationInputFps,0,240,1))
                    .addOption(bool(builder,"frame_generation_fast",v->c.frameGenerationFastPath=v,()->c.frameGenerationFastPath,defaults.frameGenerationFastPath,true))
                    .addOption(bool(builder,"frame_generation_parallel",v->c.frameGenerationParallel=v,()->c.frameGenerationParallel,defaults.frameGenerationParallel,dev.slopium.framegen.AsyncPresenter.supported()))
                    .addOption(bool(builder,"frame_generation_low_latency",v->c.frameGenerationLowLatency=v,()->c.frameGenerationLowLatency,defaults.frameGenerationLowLatency,true))
                    .addOption(bool(builder,"frame_generation_mark",v->c.frameGenerationMarkFrames=v,()->c.frameGenerationMarkFrames,defaults.frameGenerationMarkFrames,true))
                    .addOption(bool(builder,"frame_generation_counter",v->c.frameGenerationCounter=v,()->c.frameGenerationCounter,defaults.frameGenerationCounter,true))
                    .addOption(integer(builder,"frame_generation_target",v->c.frameGenerationTargetFps=v,()->c.frameGenerationTargetFps,defaults.frameGenerationTargetFps,0,240,10)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.frame_simple"))
                    .addOption(integer(builder,"frame_generation_grid",v->c.frameGenerationGridStep=v,()->c.frameGenerationGridStep,defaults.frameGenerationGridStep,1,16,1)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.frame_hybrid"))
                    .addOption(integer(builder,"frame_generation_cell",v->c.frameGenerationFlowCell=v,()->c.frameGenerationFlowCell,defaults.frameGenerationFlowCell,1,16,1))
                    .addOption(integer(builder,"frame_generation_search",v->c.frameGenerationSearchPixels=v,()->c.frameGenerationSearchPixels,defaults.frameGenerationSearchPixels,4,128,1))
                    .addOption(integer(builder,"frame_generation_rejection",v->c.frameGenerationRejectionPixels=v,()->c.frameGenerationRejectionPixels,defaults.frameGenerationRejectionPixels,1,16,1))
                    .addOption(integer(builder,"frame_generation_refinement",v->c.frameGenerationRefinement=v,()->c.frameGenerationRefinement,defaults.frameGenerationRefinement,0,4,1))
                    .addOption(bool(builder,"frame_generation_protect",v->c.frameGenerationProtect=v,()->c.frameGenerationProtect,defaults.frameGenerationProtect,true)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.frame_fsr"))
                    .addOption(bool(builder,"frame_generation_fsr_debug",v->c.frameGenerationFsrDebug=v,()->c.frameGenerationFsrDebug,defaults.frameGenerationFsrDebug,true))));

    }

    // One control owns each pair/set of legacy flags; saved alpha configurations remain readable.
    private enum Dispatch { NORMAL, BATCH, EARLY, INDEXED, QUEUE }
    private static Dispatch dispatch(SlopiumConfig c) {
        if (c.tickerBank) return c.linearTicks ? (c.wakeQueue ? Dispatch.QUEUE : Dispatch.INDEXED) : Dispatch.EARLY;
        return c.batchCreateTicks ? Dispatch.BATCH : Dispatch.NORMAL;
    }
    private static void setDispatch(SlopiumConfig c, Dispatch value) {
        c.wakeQueue = value == Dispatch.QUEUE;
        c.linearTicks = value == Dispatch.INDEXED || c.wakeQueue;
        c.tickerBank = value == Dispatch.EARLY || c.linearTicks;
        c.batchCreateTicks = value != Dispatch.NORMAL;
    }

    private enum Visibility { OFF, OPAQUE, ANY, ALL }
    private enum BlockModels { SHOW, NEAR, HIDE }
    private enum TickMode { OFF, OPAQUE, ANY, DISTANCE, ENTITY_CULLING }
    private enum Connections { SHOW, NEAR, HIDE }

    private static TickMode tickMode(SlopiumConfig c) {
        if (c.occludeCreateTicks) return c.tickAnyBlock ? TickMode.ANY : TickMode.OPAQUE;
        if (c.distanceCreateTicks) return TickMode.DISTANCE;
        return c.throttleHiddenCreate && Slopium.createTickIntegrationAvailable() ? TickMode.ENTITY_CULLING : TickMode.OFF;
    }
    private static void setTickMode(SlopiumConfig c, TickMode mode) {
        c.freezeCreateClientTicks = false;
        c.occludeCreateTicks = mode == TickMode.OPAQUE || mode == TickMode.ANY;
        c.tickAnyBlock = mode == TickMode.ANY;
        c.distanceCreateTicks = mode == TickMode.DISTANCE;
        c.throttleHiddenCreate = mode == TickMode.ENTITY_CULLING;
    }
    private EnumOptionBuilder<Visibility> wall(ConfigBuilder b, String key, Consumer<Boolean> activeSet, Supplier<Boolean> active,
            Consumer<Boolean> anySet, Supplier<Boolean> any, Consumer<Boolean> allSet, Supplier<Boolean> all, boolean available) {
        return mode(b, key, Visibility.class, v -> { allSet.accept(v == Visibility.ALL); activeSet.accept(v == Visibility.OPAQUE || v == Visibility.ANY); anySet.accept(v == Visibility.ANY); },
            () -> all.get() ? Visibility.ALL : !active.get() ? Visibility.OFF : any.get() ? Visibility.ANY : Visibility.OPAQUE, key.equals("particle_visibility") ? Visibility.OPAQUE : Visibility.ANY, available);
    }
    private <E extends Enum<E>> EnumOptionBuilder<E> mode(ConfigBuilder b, String key, Class<E> type, Consumer<E> set, Supplier<E> get, E defaults, boolean available) {
        var values = java.util.EnumSet.allOf(type);
        if (!Slopium.createTickIntegrationAvailable()) values.removeIf(v -> v.name().equals("ENTITY_CULLING"));
        return b.createEnumOption(id(key), type).setName(text(key)).setTooltip(tooltip(key))
            .setStorageHandler(storage).setBinding(set, get).setDefaultValue(defaults)
            .setAllowedValues(values)
            .setEnabledProvider(state -> available && allowed(key, state), dependencies(key))
            .setElementNameProvider(value -> text(value.name().equals("ALL") ? key + ".all" : "value." + type.getSimpleName() + "." + value.name()));
    }
    private BooleanOptionBuilder bool(ConfigBuilder b, String key, Consumer<Boolean> set, Supplier<Boolean> get, boolean defaults, boolean available) {
        return b.createBooleanOption(id(key)).setName(text(key)).setTooltip(tooltip(key))
            .setStorageHandler(storage).setBinding(set, get).setDefaultValue(defaults)
            .setEnabledProvider(state -> available && allowed(key, state), dependencies(key)).setImpact(OptionImpact.VARIES);
    }
    private IntegerOptionBuilder integer(ConfigBuilder b, String key, Consumer<Integer> set, Supplier<Integer> get, int defaults, int min, int max, int step) {
        var slider=b.createIntegerOption(id(key)).setName(text(key)).setTooltip(tooltip(key).copy().append(text("number.hint")))
            .setStorageHandler(storage).setBinding(set, get).setDefaultValue(defaults).setRange(min, max, step)
            .setEnabledProvider(state -> allowed(key, state), dependencies(key))
            .setValueFormatter(value -> key.equals("create_visual_budget")
                ? value==0 ? text("budget_off") : Component.translatable("slopium.budget_value",value)
                : key.equals("frame_generation_multiplier")?Component.translatable("slopium.frame_generation_multiplier.value",value,value-1):key.equals("frame_generation_target")&&value==0?text("frame_generation_target.unlimited"):key.equals("frame_generation_input")&&value==0?text("frame_generation_input.unlimited"):Component.literal(Integer.toString(value)));
        // A reduced model is useful only before the item disappears completely.
        if(key.equals("item_lod_distance") || key.equals("item_impostor_distance"))
            slider.setRangeProvider(state -> new net.caffeinemc.mods.sodium.api.config.option.Range(0,
                state.readBooleanOption(id("item_range")) ? Math.max(0,state.readIntOption(id("item_render_distance"))-1) : max,1),
                id("item_range"),id("item_render_distance"));
        return slider;
    }
    private static final java.util.Map<String,String> PARENTS = java.util.Map.ofEntries(
        java.util.Map.entry("room_sections","camera_culling"),
        java.util.Map.entry("terrain_screen","distant_geometry"),
        java.util.Map.entry("visible_sections","gpu_glass_culling"), java.util.Map.entry("spatial_culling","camera_culling"),
        java.util.Map.entry("minimum_sections","visible_sections"),java.util.Map.entry("section_obstacles","visible_sections"),
        java.util.Map.entry("particle_render_distance", "particle_range"), java.util.Map.entry("particles_per_tick", "particle_budget"),
        java.util.Map.entry("factory_item_distance", "factory_items"), java.util.Map.entry("factory_bulb_distance", "factory_bulbs"),
        java.util.Map.entry("item_render_distance", "item_range"), java.util.Map.entry("item_lod_distance", "item_lod"),
        java.util.Map.entry("item_impostor_distance", "item_impostors"),
        java.util.Map.entry("create_visual_budget", "create_visuals"), java.util.Map.entry("create_visual_distance", "create_visuals"), java.util.Map.entry("create_visual_interval", "create_visuals"),
        java.util.Map.entry("light_cache", "indexed_lighting"), java.util.Map.entry("sable_light", "create_light"));
    private static String override(String key) {
        if (key.startsWith("particle") && !key.equals("particle_visibility")) return "particle_visibility";
        if (key.startsWith("create_visual")) return "animation_visibility";
        return null;
    }
    public enum SectionObstacles { OPAQUE,ANY }
    private static ResourceLocation[] dependencies(String key) {
        if(key.equals("frame_generation_low_latency"))return new ResourceLocation[]{id("frame_generation_mode")};
        var result = new java.util.ArrayList<ResourceLocation>();
        if (!key.equals("enabled") && !key.equals("diagnostics")&&!key.startsWith("frame_generation_")) result.add(id("enabled"));
        if(key.startsWith("frame_generation_")&&!key.equals("frame_generation_mode"))result.add(id("frame_generation_mode"));
        if(key.startsWith("frame_generation_")&&!key.equals("frame_generation_mode")&&!key.equals("frame_generation_low_latency"))result.add(id("frame_generation_low_latency"));
        if(key.startsWith("frame_generation_")&&!key.equals("frame_generation_mode")&&!key.equals("frame_generation_parallel"))result.add(id("frame_generation_parallel"));
        if(key.equals("frame_generation_cell")||key.equals("frame_generation_search")||key.equals("frame_generation_rejection")||key.equals("frame_generation_refinement")||key.equals("frame_generation_protect"))result.add(id("frame_generation_multiplier"));
        if(key.startsWith("frame_generation_")&&!key.equals("frame_generation_mode")&&!key.equals("frame_generation_amortize")&&!key.equals("frame_generation_parallel"))result.add(id("frame_generation_amortize"));
        String parent = PARENTS.get(key), override = override(key);
        if (parent != null) result.add(id(parent));
        if (key.equals("terrain_screen")) result.add(id("camera_culling"));
        if (override != null) result.add(id(override));
        if (key.equals("create_visibility") || key.startsWith("factory_") || key.equals("panel_lod") || key.equals("group_bounds") || key.equals("be_render_distance")) result.add(id("block_models"));
        if (key.startsWith("factory_") || key.equals("panel_lod")) result.add(id("create_visibility"));
        if (key.equals("panel_lod")) {
            result.add(id("factory_items"));
            result.add(id("factory_connection_mode"));
        }
        if (key.equals("minimum_sections") || key.equals("section_obstacles")) result.add(id("gpu_glass_culling"));
        if (key.equals("hidden_grace")) {
            result.add(id("city_cadence"));
            result.add(id("create_tick_interval"));
        }
        if (key.equals("item_lod") || key.equals("item_lod_distance") || key.equals("item_impostors") || key.equals("item_impostor_distance")) {
            result.add(id("item_range"));
            result.add(id("item_render_distance"));
        }
        if (key.equals("factory_connection_distance")) result.add(id("factory_connection_mode"));
        if (key.equals("tick_interval") || key.equals("hidden_grace") || key.equals("protected_distance") || key.equals("create_tick_distance") || key.equals("create_tick_bank") || key.equals("city_cadence") || key.equals("create_tick_interval")) result.add(id("create_tick_mode"));
        return result.toArray(ResourceLocation[]::new);
    }
    private static boolean allowed(String key, net.caffeinemc.mods.sodium.api.config.ConfigState state) {
        if (key.equals("enabled") || key.equals("diagnostics")) return true;
        if (!key.startsWith("frame_generation_")&&!state.readBooleanOption(id("enabled"))) return false;
        if(key.startsWith("frame_generation_")&&!key.equals("frame_generation_mode")) {
            var fg=state.readEnumOption(id("frame_generation_mode"),FrameGenerationMode.class);
            if(key.equals("frame_generation_parallel"))return fg!=FrameGenerationMode.OFF;
            if(key.equals("frame_generation_low_latency"))return fg!=FrameGenerationMode.OFF;
            if(key.equals("frame_generation_amortize"))return fg!=FrameGenerationMode.OFF;
            boolean amortize=state.readBooleanOption(id("frame_generation_amortize"));
            if(key.equals("frame_generation_multiplier"))return fg!=FrameGenerationMode.OFF&&!amortize;
            boolean parallel=fg!=FrameGenerationMode.OFF&&state.readBooleanOption(id("frame_generation_parallel"));
            if(key.equals("frame_generation_fast")||key.equals("frame_generation_mark"))return fg!=FrameGenerationMode.OFF&&!parallel;
            if(key.equals("frame_generation_grid"))return fg==FrameGenerationMode.SIMPLE&&!parallel;
            if(parallel&&(key.equals("frame_generation_cell")||key.equals("frame_generation_search")||key.equals("frame_generation_rejection")||key.equals("frame_generation_refinement")||key.equals("frame_generation_protect")))return true;
            if(key.equals("frame_generation_target")||key.equals("frame_generation_input")||key.equals("frame_generation_multiplier")||key.equals("frame_generation_mark")||key.equals("frame_generation_counter")||key.equals("frame_generation_fast"))return fg!=FrameGenerationMode.OFF;
            if(key.equals("frame_generation_fsr_debug"))return fg==FrameGenerationMode.FSR&&!state.readBooleanOption(id("frame_generation_low_latency"));
            return fg==FrameGenerationMode.FSR&&(state.readBooleanOption(id("frame_generation_low_latency"))||amortize||state.readIntOption(id("frame_generation_multiplier"))>2);
        }
        String parent = PARENTS.get(key), override = override(key);
        if (parent != null && !state.readBooleanOption(id(parent))) return false;
        if (key.equals("terrain_screen") && !state.readBooleanOption(id("camera_culling"))) return false;
        if (override != null && state.readEnumOption(id(override), Visibility.class) == Visibility.ALL) return false;
        if ((key.equals("create_visibility") || key.startsWith("factory_")) && state.readEnumOption(id("block_models"), BlockModels.class) == BlockModels.HIDE) return false;
        if (key.startsWith("factory_") && state.readEnumOption(id("create_visibility"), Visibility.class) == Visibility.ALL) return false;
        if (key.equals("visible_sections") || key.equals("minimum_sections") || key.equals("section_obstacles"))
            return state.readBooleanOption(id("gpu_glass_culling")) && !Slopium.loaded("iris") && !Slopium.loaded("oculus");
        if (key.equals("panel_lod")) return Slopium.loaded("create")
            && state.readEnumOption(id("block_models"), BlockModels.class) != BlockModels.HIDE
            && state.readEnumOption(id("create_visibility"), Visibility.class) != Visibility.ALL
            && (state.readBooleanOption(id("factory_items"))
                || state.readEnumOption(id("factory_connection_mode"), Connections.class) == Connections.NEAR);
        if ((key.equals("item_lod") || key.equals("item_lod_distance") || key.equals("item_impostors") || key.equals("item_impostor_distance"))
            && state.readBooleanOption(id("item_range")) && state.readIntOption(id("item_render_distance"))==0) return false;
        if (key.equals("be_render_distance") || key.equals("group_bounds")) return state.readEnumOption(id("block_models"), BlockModels.class) == BlockModels.NEAR;
        if (key.startsWith("factory_") && !Slopium.loaded("create")) return false;
        if (key.startsWith("create_visual_") && (!Slopium.loaded("create") || !Slopium.loaded("flywheel"))) return false;
        if (key.equals("factory_connection_distance")) return state.readEnumOption(id("factory_connection_mode"), Connections.class) == Connections.NEAR;
        if (key.equals("tick_interval") || key.equals("hidden_grace") || key.equals("protected_distance") || key.equals("create_tick_distance") || key.equals("create_tick_bank") || key.equals("city_cadence") || key.equals("create_tick_interval")) {
            if (!Slopium.loaded("create")) return false;
            TickMode mode = state.readEnumOption(id("create_tick_mode"), TickMode.class);
            if (key.equals("hidden_grace") && mode == TickMode.DISTANCE)
                return !state.readBooleanOption(id("city_cadence")) || state.readIntOption(id("create_tick_interval"))<=10;
            if (key.equals("protected_distance")) return mode == TickMode.ENTITY_CULLING && Slopium.createTickIntegrationAvailable();
            if (key.equals("create_tick_distance") || key.equals("create_tick_bank") || key.equals("city_cadence") || key.equals("create_tick_interval")) return mode == TickMode.DISTANCE;
            return mode == TickMode.OPAQUE || mode == TickMode.ANY || mode == TickMode.ENTITY_CULLING && Slopium.createTickIntegrationAvailable();
        }
        return true;
    }
    private static Component tooltip(String key) {
        var result = text(key + ".tooltip").copy();
        if(key.equals("frame_generation_mode"))
            result.append("\n\n").append(text("generator_unavailable"));
        String parent = PARENTS.get(key), fullCut = override(key);
        if (parent != null) result.append(Component.translatable("slopium.hint.parent", text(parent)));
        if (fullCut != null) result.append(Component.translatable("slopium.hint.override", text(fullCut)));
        if (key.equals("create_visibility") || key.startsWith("factory_"))
            result.append(Component.translatable("slopium.hint.override", text("block_models")));
        if (key.startsWith("factory_")) result.append(Component.translatable("slopium.hint.override", text("create_visibility")));
        if (key.equals("be_render_distance")) result.append(text("hint.block_radius"));
        if (key.startsWith("factory_") && key.endsWith("_distance")) result.append(text("hint.panel_range"));
        return result;
    }
    private static boolean classPresent(String name) {
        return SlopiumOptions.class.getClassLoader().getResource(name.replace('.', '/') + ".class") != null;
    }
    private static ResourceLocation id(String key) { return ResourceLocation.fromNamespaceAndPath("slopium", key); }
    private static Component text(String key) { return Component.translatable("slopium." + key); }
}
