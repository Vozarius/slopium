package dev.slopium.mixin;

import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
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

    // Keep the shared entry point, including calls redirected by compatibility mods.
    // Use Sodium's arguments directly instead of capturing locals or looking up the dispatcher again.
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(
        method = "renderBlockEntities(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/RenderBuffers;Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;FLnet/minecraft/client/renderer/MultiBufferSource$BufferSource;DDDLnet/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher;Lnet/minecraft/client/player/LocalPlayer;Lcom/llamalad7/mixinextras/sugar/ref/LocalBooleanRef;)V",
        at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSection;getCulledBlockEntities()[Lnet/minecraft/world/level/block/entity/BlockEntity;"))
    private BlockEntity[] slopium$section(BlockEntity[] list, PoseStack pose, RenderBuffers buffers,
            Long2ObjectMap<?> breaking, float partial, MultiBufferSource.BufferSource source,
            double x, double y, double z, BlockEntityRenderDispatcher dispatcher, LocalPlayer player, LocalBooleanRef glowing) {
        return dev.slopium.visibility.SectionDrawBudget.filter(list,x,y,z,dispatcher);
    }

    // Global lists include long belts and chains. Require current bounds of
    // every member to be outside the existing radius, even for distant origins.
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method="renderGlobalBlockEntities",
        at=@At(value="INVOKE", target="Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSection;getGlobalBlockEntities()[Lnet/minecraft/world/level/block/entity/BlockEntity;"))
    private BlockEntity[] slopium$global(BlockEntity[] list, PoseStack pose, RenderBuffers buffers,
            Long2ObjectMap<?> breaking, float partial, MultiBufferSource.BufferSource source,
            double x, double y, double z, BlockEntityRenderDispatcher dispatcher, LocalPlayer player, LocalBooleanRef glowing) {
        var result = dev.slopium.visibility.SectionDrawBudget.filter(list,x,y,z,dispatcher);
        if (list != null && result == null && SlopiumConfig.get().diagnostics)
            dev.slopium.visibility.SectionDrawBudget.globalEntries += list.length;
        return result;
    }

    @Inject(method = "renderBlockEntity", at = @At("HEAD"), cancellable = true)
    private static void slopium$distance(PoseStack pose, RenderBuffers buffers, Long2ObjectMap<?> breaking,
            float partial, MultiBufferSource.BufferSource source, double x, double y, double z,
            BlockEntityRenderDispatcher dispatcher, BlockEntity be, LocalPlayer player, LocalBooleanRef glowing, CallbackInfo ci) {
        var c = SlopiumConfig.get();
        if (!c.enabled) return;
        boolean belts = c.cameraCulling && dev.slopium.client.Slopium.createAvailable();
        if ((c.limitBlockEntityRendering || belts) && be.getLevel() != null
                && !SableGuard.protects(be.getLevel(), be.getBlockPos())) {
            var renderer = dispatcher.getRenderer(be);
            if (c.limitBlockEntityRendering && renderer != null
                    && RenderBudget.outside(renderer.getRenderBoundingBox(be), x, y, z,
                        RenderBudget.radius(c.blockEntityRenderDistance))) {
                if (c.diagnostics) SlopiumStats.blockEntityDrawsSkipped++;
                ci.cancel(); return;
            }
            // Reuse the same dispatcher lookup and Sable check for the belt pass.
            if (belts && dev.slopium.visibility.BeltDraw.empty(be,renderer)) {
                ci.cancel(); return;
            }
        }
        // A stale centre ray alone cannot hide a moving arm or a long conveyor.
        if ((c.hideAllCreateModels && dev.slopium.visibility.ProcessedBlocks.allows(be)
                || (c.occludeCreateRendering
                    ? Boolean.TRUE.equals(CreateWallControl.modelDecision(be, c.createRenderAnyBlock, c.cameraCulling))
                    : c.cameraCulling && CreateWallControl.outsideCamera(be)))) {
            if (c.diagnostics) SlopiumStats.wallCreateDrawsSkipped++;
            ci.cancel(); return;
        }
    }

    @Inject(method="renderBlockEntity",at=@At(value="INVOKE",target=
        "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher;render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V"),require=0)
    private static void slopium$beforeCall(CallbackInfo ci, @com.llamalad7.mixinextras.sugar.Local(argsOnly=true) BlockEntity blockEntity) {
        dev.slopium.client.FrameProbe.enter(blockEntity,false);
    }
    @Inject(method="renderBlockEntity",at=@At(value="INVOKE",shift=At.Shift.AFTER,target=
        "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher;render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V"),require=0)
    private static void slopium$afterCall(CallbackInfo ci) {dev.slopium.client.FrameProbe.leave();}
}
