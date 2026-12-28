package dev.slopium.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorBlockEntity;
import com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorRenderer;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.slopium.client.SlopiumConfig;
import dev.slopium.visibility.ProcessedBlocks;
import dev.slopium.visibility.SableGuard;
import dev.slopium.visibility.VisibilityPool;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ChainConveyorRenderer.class, remap = false)
public abstract class ChainSegmentMixin {
    // Only the straight strip. The moving packages, guards and wheels keep their own bounds.
    @ModifyExpressionValue(method = "renderChains", at = @At(value = "INVOKE",
        target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object slopium$visibleSpan(Object value, @Local(argsOnly = true) ChainConveyorBlockEntity be) {
        var c = SlopiumConfig.get();
        if (!c.enabled || !c.cameraCulling || !(value instanceof ChainConveyorBlockEntity.ConnectionStats span)
                || !ProcessedBlocks.allows(be) || be.isVirtual() || be.getLevel() == null
                || be.getLevel() != Minecraft.getInstance().level || !VisualizationManager.supportsVisualization(be.getLevel())
                || SableGuard.protects(be.getLevel(), be.getBlockPos())) return value;
        var bounds = new AABB(span.start(), span.end()).inflate(1.0);
        return VisibilityPool.outsideCamera(bounds.getCenter(), true, bounds) ? null : value;
    }
}
