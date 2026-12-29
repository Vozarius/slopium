package dev.slopium.mixin;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.util.List;
import java.util.Set;

public final class SlopiumMixinPlugin implements IMixinConfigPlugin {
    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        // Both depth passes are unavailable with these loaders, even with no pack selected.
        // Leave Sodium's material bits and shaders and Flywheel's compute shader untouched.
        switch (mixinClassName) {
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

