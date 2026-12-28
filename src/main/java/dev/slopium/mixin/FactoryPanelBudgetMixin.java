package dev.slopium.mixin;

import com.simibubi.create.content.logistics.factoryBoard.*;
import dev.slopium.client.SlopiumConfig;
import dev.slopium.client.SlopiumStats;
import dev.slopium.visibility.RenderBudget;
import dev.slopium.visibility.FactoryDetailControl;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FactoryPanelRenderer.class, remap = false)
public abstract class FactoryPanelBudgetMixin {
    @Inject(method = "renderSafe(Lcom/simibubi/create/content/logistics/factoryBoard/FactoryPanelBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V", at = @At("HEAD"))
    private void slopium$beginBoard(FactoryPanelBlockEntity board, float partialTick,
            com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers,
            int light, int overlay, CallbackInfo ci) {
        dev.slopium.visibility.PanelLod.PREFIXES.get().begin(board.getBlockPos().asLong());
    }

    @Inject(method = "renderSafe(Lcom/simibubi/create/content/logistics/factoryBoard/FactoryPanelBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V", at = @At("RETURN"))
    private void slopium$endBoard(CallbackInfo ci) {
        dev.slopium.visibility.PanelLod.PREFIXES.get().end();
    }

    @Inject(method = "renderPath", at = @At("HEAD"), cancellable = true)
    private static void slopium$connection(FactoryPanelBehaviour panel, FactoryPanelConnection connection,
            float partialTick, com.mojang.blaze3d.vertex.PoseStack pose,
            net.minecraft.client.renderer.MultiBufferSource buffers, int light, int overlay, CallbackInfo ci) {
        var c = SlopiumConfig.get();
        boolean skip = c.enabled && c.hideFactoryConnections
            && dev.slopium.visibility.ProcessedBlocks.allows(panel.blockEntity);
        boolean eligible = !skip && c.enabled && c.factoryConnectionRange
            && panel.blockEntity instanceof FactoryPanelBlockEntity board && FactoryDetailControl.eligibleLine(board);
        if (eligible) {
            var client = Minecraft.getInstance();
            var eye = client.gameRenderer.getMainCamera().getPosition();
            var from = connection.from.pos();
            var to = panel.blockEntity.getBlockPos();
            double radius = RenderBudget.radius(c.factoryConnectionDistance) + 2.0;
            if (to.distToCenterSqr(eye) > radius * radius && from.distToCenterSqr(eye) > radius * radius) {
                skip = !(client.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                    && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                    && (hit.getBlockPos().equals(from) || hit.getBlockPos().equals(to)));
            }
        }
        dev.slopium.client.Telemetry.panelPath(skip);
        if (!skip && eligible && c.panelLod
                && dev.slopium.visibility.PanelLod.line(panel,connection,pose,buffers,light)) {
            dev.slopium.client.Telemetry.panelPathEnd();
            ci.cancel(); return;
        }
        if (skip) {
            if (c.diagnostics) SlopiumStats.factoryPathsSkipped++;
            ci.cancel();
        }
    }
    @Inject(method = "renderPath", at = @At("RETURN"))
    private static void slopium$endPath(CallbackInfo ci) {
        dev.slopium.client.Telemetry.panelPathEnd();
    }
    @Inject(method = "renderBulb", at = @At("HEAD"), cancellable = true)
    private static void slopium$bulb(FactoryPanelBehaviour panel, float partialTick,
            com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers,
            int light, int overlay, CallbackInfo ci) {
        var c = SlopiumConfig.get();
        if (c.enabled && c.factoryBulbRange && panel.blockEntity instanceof FactoryPanelBlockEntity board
                && dev.slopium.visibility.FactoryDetailControl.far(board, c.factoryBulbDistance)) {
            if (c.diagnostics) SlopiumStats.factoryBulbsSkipped++;
            ci.cancel();
        }
    }
}
