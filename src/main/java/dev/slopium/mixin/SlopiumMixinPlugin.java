package dev.slopium.mixin;

import org.objectweb.asm.tree.ClassNode;
import dev.slopium.compat.IntegrationPolicy;
import dev.slopium.compat.IntegrationPolicy.Module;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.util.List;
import java.util.Set;

public final class SlopiumMixinPlugin implements IMixinConfigPlugin {
    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    private static String version(String id) {
        var mods = net.neoforged.fml.loading.LoadingModList.get();
        if (mods == null) return "";
        for (var mod : mods.getMods()) if (mod.getModId().equals(id)) return mod.getVersion().toString();
        return "";
    }

    private static boolean supports(Module module) {
        return module.accepts(version(module.id));
    }

    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        // Both depth passes are unavailable with these loaders, even with no pack selected.
        // Leave Sodium's material bits and shaders and Flywheel's compute shader untouched.
        switch (mixinClassName) {
            case "dev.slopium.mixin.TracksProbeMixin", "dev.slopium.mixin.EmptyChainMixin" -> {
                if (!supports(Module.BOBS) || !supports(Module.TRACKS)) return false;
            }
            case "dev.slopium.mixin.SsrdEntityMixin" -> {
                if (!supports(Module.SSRD)) return false;
            }
            case "dev.slopium.mixin.XaeroMapTimingMixin", "dev.slopium.mixin.XaeroMemoryMixin",
                 "dev.slopium.mixin.XaeroWriterMixin", "dev.slopium.mixin.XaeroBenchmarkMixin" -> {
                if (!supports(Module.WORLD_MAP)) return false;
            }
            case "dev.slopium.mixin.SodiumDynamicLightsMixin" -> {
                if (!supports(Module.LIGHTS)) return false;
            }
            case "dev.slopium.mixin.CreateLightToggleMixin", "dev.slopium.mixin.SableLightToggleMixin" -> {
                if (!supports(Module.LIGHTS) || !supports(Module.CREATE_LIGHTS)) return false;
            }
            case "dev.slopium.mixin.SparkClientAnalysisMixin" -> {
                if (!supports(Module.SPARK)) return false;
            }
            case "dev.slopium.mixin.DistantRecordMixin" -> {
                if (IntegrationPolicy.terrain(version("distanthorizons")) != IntegrationPolicy.Terrain.WALL_AND_RECORDS) return false;
            }
            case "dev.slopium.mixin.DistantBufferMixin" -> {
                if (IntegrationPolicy.terrain(version("distanthorizons")) != IntegrationPolicy.Terrain.WALL_AND_MESH) return false;
            }
            case "dev.slopium.mixin.DistantRenderTimerMixin", "dev.slopium.mixin.DistantGeometryMixin" -> {
                if (IntegrationPolicy.terrain(version("distanthorizons")) == IntegrationPolicy.Terrain.OFF) return false;
            }
            case "dev.slopium.mixin.EntityCullingSnapshotMixin" -> {
                if (!IntegrationPolicy.snapshot(version("entityculling"))) return false;
            }
            case "dev.slopium.mixin.SectionMaterialMixin", "dev.slopium.mixin.SectionVertexMixin",
                 "dev.slopium.mixin.SectionShaderMixin", "dev.slopium.mixin.FlywheelSectionShaderMixin",
                 "dev.slopium.mixin.FlywheelSectionDispatchMixin" -> {
                var mods = net.neoforged.fml.loading.LoadingModList.get();
                if (mods != null && (mods.getModFileById("iris") != null || mods.getModFileById("oculus") != null)) {
                    org.slf4j.LoggerFactory.getLogger("Slopium").info("Shader integration, skipping {}", mixinClassName);
                    return false;
                }
            }
        }
        if (!targetClassName.startsWith("net.minecraft.")) {
            try {
                MixinService.getService().getBytecodeProvider().getClassNode(targetClassName);
            } catch (ClassNotFoundException | java.io.IOException e) {
                return false;
            }
        }
        return true;
    }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}

