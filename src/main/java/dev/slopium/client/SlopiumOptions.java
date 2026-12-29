package dev.slopium.client;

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
        boolean lights = Slopium.loaded("sodiumdynamiclights");
        boolean createLight = lights && Slopium.loaded("createdynlight");
        boolean sableLight = createLight && Slopium.loaded("sable") && classPresent("top.leonx.dynlight.sodium.sable.SableDynLightSource");

        builder.registerOwnModOptions()
            .setVersion(text("version").getString())
            .setNonTintedIcon(id("textures/gui/logo.png"))
            .setColorTheme(builder.createColorTheme().setBaseThemeRGB(0x72c7a6))
            .addPage(builder.createOptionPage().setName(text("page.general"))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.general"))
                    .addOption(builder.createExternalButtonOption(id("performance_analysis")).setName(text("analysis.title")).setTooltip(text("analysis.tooltip"))
                        .setScreenConsumer(parent->net.minecraft.client.Minecraft.getInstance().setScreen(new dev.slopium.benchmark.AnalysisScreen(parent))))
                    .addOption(bool(builder, "enabled", v -> c.enabled = v, () -> c.enabled, true, true))
                    .addOption(bool(builder, "nv_terrain", v->c.nvidiumTerrain=v, ()->c.nvidiumTerrain, true, true))
                    .addOption(bool(builder, "camera_culling", v -> c.cameraCulling = v, () -> c.cameraCulling, false, true))
                    .addOption(bool(builder, "gpu_glass_culling", v -> c.gpuGlassCulling = v, () -> c.gpuGlassCulling, false, true))
                    .addOption(bool(builder, "budget_xaero_writer", v -> c.budgetXaeroWriter = v, () -> c.budgetXaeroWriter, false, Slopium.loaded("xaeroworldmap")))
                    .addOption(bool(builder, "pause_xaero_benchmark", v -> c.pauseXaeroBenchmark = v, () -> c.pauseXaeroBenchmark, false, Slopium.loaded("xaeroworldmap"))))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.diagnostics"))
                    .addOption(bool(builder, "diagnostics", v -> c.diagnostics = v, () -> c.diagnostics, false, true)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.sections"))
                    .addOption(bool(builder,"visible_sections",v->c.visibleSections=v,()->c.visibleSections,false,true))
                    .addOption(integer(builder,"minimum_sections",v->c.minimumSections=v,()->dev.slopium.visibility.SectionVisibility.minimum(),2,0,31,1)
                        .setRangeProvider(state->new net.caffeinemc.mods.sodium.api.config.option.Range(0,Math.max(0,state.readIntOption(ResourceLocation.parse("sodium:general.render_distance"))-1),1),ResourceLocation.parse("sodium:general.render_distance")))
                    .addOption(mode(builder,"section_obstacles",SectionObstacles.class,v->c.sectionsAnyBlock=v==SectionObstacles.ANY,()->c.sectionsAnyBlock?SectionObstacles.ANY:SectionObstacles.OPAQUE,SectionObstacles.OPAQUE,true)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.lights"))
                    .addOption(bool(builder, "indexed_lighting", v -> c.indexedLighting = v, () -> c.indexedLighting, true, lights))
                    .addOption(bool(builder, "light_cache", v -> c.lightQueryCache = v, () -> c.lightQueryCache, true, lights))
                    .addOption(bool(builder, "create_light", v -> c.createLight = v, () -> c.createLight, true, createLight))
                    .addOption(bool(builder, "sable_light", v -> c.sableLight = v, () -> c.sableLight, true, sableLight))))
            .addPage(builder.createOptionPage().setName(text("page.frame_generation"))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.frame_generation"))
                    .addOption(mode(builder,"frame_generation_mode",FrameGenerationMode.class,v->c.frameGenerationMode=v,()->c.frameGenerationMode,FrameGenerationMode.OFF,true))
                    .addOption(bool(builder,"frame_generation_amortize",v->c.frameGenerationAmortize=v,()->c.frameGenerationAmortize,false,true))
                    .addOption(integer(builder,"frame_generation_multiplier",v->c.frameGenerationMultiplier=v,()->c.frameGenerationMultiplier,2,2,32,1))
                    .addOption(integer(builder,"frame_generation_input",v->c.frameGenerationInputFps=v,()->c.frameGenerationInputFps,0,0,240,1))
                    .addOption(bool(builder,"frame_generation_fast",v->c.frameGenerationFastPath=v,()->c.frameGenerationFastPath,false,true))
                    .addOption(bool(builder,"frame_generation_parallel",v->c.frameGenerationParallel=v,()->c.frameGenerationParallel,false,dev.slopium.framegen.AsyncPresenter.supported()))
                    .addOption(bool(builder,"frame_generation_low_latency",v->c.frameGenerationLowLatency=v,()->c.frameGenerationLowLatency,true,true))
                    .addOption(bool(builder,"frame_generation_mark",v->c.frameGenerationMarkFrames=v,()->c.frameGenerationMarkFrames,false,true))
                    .addOption(bool(builder,"frame_generation_counter",v->c.frameGenerationCounter=v,()->c.frameGenerationCounter,true,true))
                    .addOption(integer(builder,"frame_generation_target",v->c.frameGenerationTargetFps=v,()->c.frameGenerationTargetFps,0,0,240,10)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.frame_simple"))
                    .addOption(integer(builder,"frame_generation_grid",v->c.frameGenerationGridStep=v,()->c.frameGenerationGridStep,4,1,16,1)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.frame_hybrid"))
                    .addOption(integer(builder,"frame_generation_cell",v->c.frameGenerationFlowCell=v,()->c.frameGenerationFlowCell,8,1,16,1))
                    .addOption(integer(builder,"frame_generation_search",v->c.frameGenerationSearchPixels=v,()->c.frameGenerationSearchPixels,16,4,128,1))
                    .addOption(integer(builder,"frame_generation_rejection",v->c.frameGenerationRejectionPixels=v,()->c.frameGenerationRejectionPixels,4,1,16,1))
                    .addOption(integer(builder,"frame_generation_refinement",v->c.frameGenerationRefinement=v,()->c.frameGenerationRefinement,1,0,4,1))
                    .addOption(bool(builder,"frame_generation_protect",v->c.frameGenerationProtect=v,()->c.frameGenerationProtect,true,true)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.frame_fsr"))
                    .addOption(bool(builder,"frame_generation_fsr_debug",v->c.frameGenerationFsrDebug=v,()->c.frameGenerationFsrDebug,false,true))))
            .addPage(builder.createOptionPage().setName(text("page.particles"))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.particle_visibility"))
                    .addOption(wall(builder, "particle_visibility", v -> c.occludeParticles = v, () -> c.occludeParticles, v -> c.opaqueGlassParticles = v, () -> c.opaqueGlassParticles, v -> c.disableParticles = v, () -> c.disableParticles, true))
                    .addOption(bool(builder, "particle_range", v -> c.particleRange = v, () -> c.particleRange, false, true))
                    .addOption(integer(builder, "particle_render_distance", v -> c.particleRenderDistance = v, () -> c.particleRenderDistance, 64, 0, 512, 1)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.particle_cost"))
                    .addOption(bool(builder, "particle_light_cache", v -> c.cacheParticleLight = v, () -> c.cacheParticleLight, false, true))
                    .addOption(bool(builder, "particle_budget", v -> c.particleBudget = v, () -> c.particleBudget, false, true))
                    .addOption(integer(builder, "particles_per_tick", v -> c.particlesPerTick = v, () -> c.particlesPerTick, 128, 0, 1024, 16))))
            .addPage(builder.createOptionPage().setName(text("page.create_render"))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.processed_blocks"))
                    .addOption(builder.createExternalButtonOption(id("processed_blocks")).setName(text("processed_blocks")).setTooltip(text("processed_blocks.tooltip"))
                        .setScreenConsumer(parent->net.minecraft.client.Minecraft.getInstance().setScreen(new ProcessedBlocksScreen(parent)))))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.create_visibility"))
                    .addOption(wall(builder, "create_visibility", v -> c.occludeCreateRendering = v, () -> c.occludeCreateRendering, v -> c.createRenderAnyBlock = v, () -> c.createRenderAnyBlock, v -> c.hideAllCreateModels = v, () -> c.hideAllCreateModels, Slopium.loaded("create")))
                    .addOption(wall(builder, "flywheel_visibility", v -> c.occludeFlywheel = v, () -> c.occludeFlywheel, v -> c.flywheelAnyBlock = v, () -> c.flywheelAnyBlock, v -> c.disableFlywheelRendering = v, () -> c.disableFlywheelRendering, Slopium.loaded("flywheel"))))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.create_animation"))
                    .addOption(wall(builder, "animation_visibility", v -> c.occludeCreateAnimations = v, () -> c.occludeCreateAnimations, v -> c.animationAnyBlock = v, () -> c.animationAnyBlock, v -> c.freezeCreateAnimations = v, () -> c.freezeCreateAnimations, Slopium.loaded("create") && Slopium.loaded("flywheel")))
                    .addOption(bool(builder, "create_visuals", v -> c.throttleCreateVisuals = v, () -> c.throttleCreateVisuals, false, Slopium.loaded("create") && Slopium.loaded("flywheel")))
                    .addOption(integer(builder, "create_visual_distance", v -> c.createVisualDistance = v, () -> c.createVisualDistance, 24, 0, 512, 1))
                    .addOption(integer(builder, "create_visual_budget", v -> c.createVisualBudgetUs = v, () -> c.createVisualBudgetUs, 0, 0, 5000, 50))
                    .addOption(integer(builder, "create_visual_interval", v -> c.createVisualInterval = v, () -> c.createVisualInterval, 3, 2, 10, 1))))
            .addPage(builder.createOptionPage().setName(text("page.factory"))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.factory_items"))
                    .addOption(bool(builder, "factory_items", v -> c.factoryItemRange = v, () -> c.factoryItemRange, false, Slopium.loaded("create")))
                    .addOption(bool(builder, "panel_lod", v -> c.panelLod = v, () -> c.panelLod, false, true))
                    .addOption(integer(builder, "factory_item_distance", v -> c.factoryItemDistance = v, () -> c.factoryItemDistance, 24, 0, 512, 1)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.factory_bulbs"))
                    .addOption(bool(builder, "factory_bulbs", v -> c.factoryBulbRange = v, () -> c.factoryBulbRange, false, Slopium.loaded("create")))
                    .addOption(integer(builder, "factory_bulb_distance", v -> c.factoryBulbDistance = v, () -> c.factoryBulbDistance, 32, 0, 512, 1)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.factory_connections"))
                    .addOption(mode(builder, "factory_connection_mode", Connections.class, v -> { c.hideFactoryConnections = v == Connections.HIDE; c.factoryConnectionRange = v == Connections.NEAR; }, () -> c.hideFactoryConnections ? Connections.HIDE : c.factoryConnectionRange ? Connections.NEAR : Connections.SHOW, Connections.SHOW, Slopium.loaded("create")))
                    .addOption(integer(builder, "factory_connection_distance", v -> c.factoryConnectionDistance = v, () -> c.factoryConnectionDistance, 24, 0, 512, 1))))
            .addPage(builder.createOptionPage().setName(text("page.create_ticks"))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.tick_mode"))
                    .addOption(mode(builder, "create_tick_mode", TickMode.class, v -> setTickMode(c, v), () -> tickMode(c), TickMode.OFF, Slopium.loaded("create"))))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.tick_parameters"))
                    .addOption(integer(builder, "tick_interval", v -> c.hiddenTickInterval = v, () -> c.hiddenTickInterval, 4, 2, 10, 1))
                    .addOption(integer(builder, "hidden_grace", v -> c.hiddenGraceTicks = v, () -> c.hiddenGraceTicks, 20, 10, 100, 10))
                    .addOption(integer(builder, "protected_distance", v -> c.protectedDistance = v, () -> c.protectedDistance, 24, 16, 64, 4))
                    .addOption(bool(builder, "create_tick_bank", v -> c.tickerBank = v, () -> c.tickerBank, false, Slopium.loaded("create")))
                    .addOption(integer(builder, "create_tick_distance", v -> c.createTickDistance = v, () -> c.createTickDistance, 32, 0, 512, 1))
                    .addOption(integer(builder, "create_tick_interval", v -> c.createTickInterval = v, () -> c.createTickInterval, 4, 2, 20, 1))))
            .addPage(builder.createOptionPage().setName(text("page.world"))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.dropped_items"))
                    .addOption(bool(builder, "item_range", v -> c.limitItemRendering = v, () -> c.limitItemRendering, false, true))
                    .addOption(integer(builder, "item_render_distance", v -> c.itemRenderDistance = v, () -> c.itemRenderDistance, 64, 0, 512, 1))
                    .addOption(bool(builder, "item_lod", v -> c.itemStackLod = v, () -> c.itemStackLod, false, true))
                    .addOption(integer(builder, "item_lod_distance", v -> c.itemLodDistance = v, () -> c.itemLodDistance, 16, 0, 512, 1))
                    .addOption(bool(builder, "item_impostors", v -> c.itemImpostors = v, () -> c.itemImpostors, false, true))
                    .addOption(integer(builder, "item_impostor_distance", v -> c.itemImpostorDistance = v, () -> c.itemImpostorDistance, 24, 0, 512, 1)))
                .addOptionGroup(builder.createOptionGroup().setName(text("group.world_detail"))
                    .addOption(bool(builder, "distant_block_sounds", v -> c.cullDistantBlockSounds = v, () -> c.cullDistantBlockSounds, false, true))
                    .addOption(bool(builder, "near_cracks", v -> c.limitBreakingOverlays = v, () -> c.limitBreakingOverlays, false, true))
                    .addOption(bool(builder, "limit_mesh_workers", v -> c.limitMeshWorkers = v, () -> c.limitMeshWorkers, false, true))
                    .addOption(mode(builder, "block_models", BlockModels.class, v -> { c.disableBlockEntityRendering = v == BlockModels.HIDE; c.limitBlockEntityRendering = v == BlockModels.NEAR; }, () -> c.disableBlockEntityRendering ? BlockModels.HIDE : c.limitBlockEntityRendering ? BlockModels.NEAR : BlockModels.SHOW, BlockModels.SHOW, true))
                    .addOption(integer(builder, "be_render_distance", v -> c.blockEntityRenderDistance = v, () -> c.blockEntityRenderDistance, 64, 0, 512, 1))
                    .addOption(bool(builder, "texture_interpolation", v -> c.disableTextureInterpolation = v, () -> c.disableTextureInterpolation, false, true))
                    .addOption(bool(builder, "disable_ambient", v -> c.disableAmbientEffects = v, () -> c.disableAmbientEffects, false, true))));

    }

    // One control owns each pair/set of legacy flags; saved alpha configurations remain readable.
    private enum Visibility { OFF, OPAQUE, ANY, ALL }
    private enum BlockModels { SHOW, NEAR, HIDE }
    private enum TickMode { OFF, OPAQUE, ANY, DISTANCE, ENTITY_CULLING, ALL }
    private enum Connections { SHOW, NEAR, HIDE }

    private static TickMode tickMode(SlopiumConfig c) {
        if (c.freezeCreateClientTicks) return TickMode.ALL;
        if (c.occludeCreateTicks) return c.tickAnyBlock ? TickMode.ANY : TickMode.OPAQUE;
        if (c.distanceCreateTicks) return TickMode.DISTANCE;
        return c.throttleHiddenCreate && Slopium.loaded("entityculling") ? TickMode.ENTITY_CULLING : TickMode.OFF;
    }
    private static void setTickMode(SlopiumConfig c, TickMode mode) {
        c.freezeCreateClientTicks = mode == TickMode.ALL;
        c.occludeCreateTicks = mode == TickMode.OPAQUE || mode == TickMode.ANY;
        c.tickAnyBlock = mode == TickMode.ANY;
        c.distanceCreateTicks = mode == TickMode.DISTANCE;
        c.throttleHiddenCreate = mode == TickMode.ENTITY_CULLING;
    }
    private EnumOptionBuilder<Visibility> wall(ConfigBuilder b, String key, Consumer<Boolean> activeSet, Supplier<Boolean> active,
            Consumer<Boolean> anySet, Supplier<Boolean> any, Consumer<Boolean> allSet, Supplier<Boolean> all, boolean available) {
        return mode(b, key, Visibility.class, v -> { allSet.accept(v == Visibility.ALL); activeSet.accept(v == Visibility.OPAQUE || v == Visibility.ANY); anySet.accept(v == Visibility.ANY); },
            () -> all.get() ? Visibility.ALL : !active.get() ? Visibility.OFF : any.get() ? Visibility.ANY : Visibility.OPAQUE, Visibility.OFF, available);
    }
    private <E extends Enum<E>> EnumOptionBuilder<E> mode(ConfigBuilder b, String key, Class<E> type, Consumer<E> set, Supplier<E> get, E defaults, boolean available) {
        var values = java.util.EnumSet.allOf(type);
        if (!Slopium.loaded("entityculling")) values.removeIf(v -> v.name().equals("ENTITY_CULLING"));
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
        return b.createIntegerOption(id(key)).setName(text(key)).setTooltip(tooltip(key).copy().append(text("number.hint")))
            .setStorageHandler(storage).setBinding(set, get).setDefaultValue(defaults).setRange(min, max, step)
            .setEnabledProvider(state -> allowed(key, state), dependencies(key))
            .setValueFormatter(value -> key.equals("frame_generation_multiplier")?Component.translatable("slopium.frame_generation_multiplier.value",value,value-1):key.equals("frame_generation_target")&&value==0?text("frame_generation_target.unlimited"):key.equals("frame_generation_input")&&value==0?text("frame_generation_input.unlimited"):Component.literal(Integer.toString(value)));
    }
    private static final java.util.Map<String,String> PARENTS = java.util.Map.ofEntries(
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
        if (override != null) result.add(id(override));
        if (key.equals("create_visibility") || key.startsWith("factory_") || key.equals("be_render_distance")) result.add(id("block_models"));
        if (key.startsWith("factory_")) result.add(id("create_visibility"));
        if (key.equals("factory_connection_distance")) result.add(id("factory_connection_mode"));
        if (key.equals("tick_interval") || key.equals("hidden_grace") || key.equals("protected_distance") || key.equals("create_tick_distance") || key.equals("create_tick_bank") || key.equals("create_tick_interval")) result.add(id("create_tick_mode"));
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
            if(key.equals("frame_generation_grid"))return fg==FrameGenerationMode.SIMPLE;
            if(key.equals("frame_generation_fsr_debug"))return fg==FrameGenerationMode.FSR&&!state.readBooleanOption(id("frame_generation_low_latency"));
            return fg==FrameGenerationMode.FSR&&(state.readBooleanOption(id("frame_generation_low_latency"))||amortize||state.readIntOption(id("frame_generation_multiplier"))>2);
        }
        String parent = PARENTS.get(key), override = override(key);
        if (parent != null && !state.readBooleanOption(id(parent))) return false;
        if (override != null && state.readEnumOption(id(override), Visibility.class) == Visibility.ALL) return false;
        if ((key.equals("create_visibility") || key.startsWith("factory_")) && state.readEnumOption(id("block_models"), BlockModels.class) == BlockModels.HIDE) return false;
        if (key.startsWith("factory_") && state.readEnumOption(id("create_visibility"), Visibility.class) == Visibility.ALL) return false;
        if (key.equals("be_render_distance")) return state.readEnumOption(id("block_models"), BlockModels.class) == BlockModels.NEAR;
        if (key.startsWith("factory_") && !Slopium.loaded("create")) return false;
        if (key.startsWith("create_visual_") && (!Slopium.loaded("create") || !Slopium.loaded("flywheel"))) return false;
        if (key.equals("factory_connection_distance")) return state.readEnumOption(id("factory_connection_mode"), Connections.class) == Connections.NEAR;
        if (key.equals("tick_interval") || key.equals("hidden_grace") || key.equals("protected_distance") || key.equals("create_tick_distance") || key.equals("create_tick_bank") || key.equals("create_tick_interval")) {
            if (!Slopium.loaded("create")) return false;
            TickMode mode = state.readEnumOption(id("create_tick_mode"), TickMode.class);
            if (key.equals("protected_distance")) return mode == TickMode.ENTITY_CULLING && Slopium.loaded("entityculling");
            if (key.equals("create_tick_distance") || key.equals("create_tick_bank") || key.equals("create_tick_interval")) return mode == TickMode.DISTANCE;
            return mode == TickMode.OPAQUE || mode == TickMode.ANY || mode == TickMode.ENTITY_CULLING && Slopium.loaded("entityculling");
        }
        return true;
    }
    private static Component tooltip(String key) {
        var result = text(key + ".tooltip").copy();
        if(key.equals("frame_generation_mode")&&dev.slopium.framegen.FrameGeneration.conflictingGenerator())
            result=text("frame_generation.conflict").copy().withStyle(net.minecraft.ChatFormatting.RED).append("\n\n").append(result);
        String parent = PARENTS.get(key), fullCut = override(key);
        if (parent != null) result.append(Component.translatable("slopium.hint.parent", text(parent)));
        if (fullCut != null) result.append(Component.translatable("slopium.hint.override", text(fullCut)));
        if (key.equals("create_visibility") || key.startsWith("factory_"))
            result.append(Component.translatable("slopium.hint.override", text("block_models")));
        if (key.startsWith("factory_")) result.append(Component.translatable("slopium.hint.override", text("create_visibility")));
        if (key.equals("be_render_distance")) result.append(text("hint.block_radius"));
        return result;
    }
    private static boolean classPresent(String name) {
        return SlopiumOptions.class.getClassLoader().getResource(name.replace('.', '/') + ".class") != null;
    }
    private static ResourceLocation id(String key) { return ResourceLocation.fromNamespaceAndPath("slopium", key); }
    private static Component text(String key) { return Component.translatable("slopium." + key); }
}
