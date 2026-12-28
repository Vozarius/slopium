package dev.slopium.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.slopium.client.SlopiumConfig;
import dev.slopium.client.SlopiumStats;
import dev.slopium.visibility.RenderBudget;
import dev.slopium.visibility.CreateWallControl;
import dev.slopium.visibility.SableGuard;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer")
public abstract class SodiumBlockEntityBudgetMixin {
    @Inject(method = "renderBlockEntities(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/RenderBuffers;Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;Lnet/minecraft/client/Camera;FLcom/llamalad7/mixinextras/sugar/ref/LocalBooleanRef;)V",
        at = @At("HEAD"), cancellable = true)
    private void slopium$wholePass(CallbackInfo ci) {
        var c = SlopiumConfig.get();
        if (c.enabled && c.disableBlockEntityRendering) {
            if (c.diagnostics) SlopiumStats.sodiumPassesSkipped++;
            ci.cancel();
        }
    }

    @Inject(method = "renderBlockEntity", at = @At("HEAD"), cancellable = true)
    private static void slopium$distance(CallbackInfo ci, @Local(argsOnly = true) BlockEntity be,
            @Local(argsOnly = true, ordinal = 0) double x,
            @Local(argsOnly = true, ordinal = 1) double y,
            @Local(argsOnly = true, ordinal = 2) double z) {
        var c = SlopiumConfig.get();
        // Sodium's ordinary BE pass never consumes the GPU terrain/instance mask.
        if (c.enabled && c.cameraCulling && dev.slopium.client.Slopium.createAvailable()
                && dev.slopium.visibility.BeltDraw.empty(be)) {
            ci.cancel();
            return;
        }
        // Reject out-of-range bounds before allocating visibility work for this pass.
        if (c.enabled && c.limitBlockEntityRendering && be.getLevel() != null
                && !SableGuard.protects(be.getLevel(), be.getBlockPos())) {
            var renderer = net.minecraft.client.Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(be);
            if (renderer != null && RenderBudget.outside(renderer.getRenderBoundingBox(be), x, y, z,
                    RenderBudget.radius(c.blockEntityRenderDistance))) {
                if (c.diagnostics) SlopiumStats.blockEntityDrawsSkipped++;
                ci.cancel();
                return;
            }
        }
        // A stale centre ray alone cannot hide a moving arm or a long conveyor.
        if (c.enabled && (c.hideAllCreateModels && dev.slopium.visibility.ProcessedBlocks.allows(be)
                || (c.occludeCreateRendering
                    ? Boolean.TRUE.equals(CreateWallControl.modelDecision(be, c.createRenderAnyBlock, c.cameraCulling))
                    : c.cameraCulling && CreateWallControl.outsideCamera(be)))) {
            if (c.diagnostics) SlopiumStats.wallCreateDrawsSkipped++;
            ci.cancel(); return;
        }
    }
}
