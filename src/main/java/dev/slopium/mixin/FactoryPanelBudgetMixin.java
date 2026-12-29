package dev.slopium.mixin;

import com.simibubi.create.content.logistics.factoryBoard.*;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import dev.slopium.visibility.PanelLod;
import dev.slopium.visibility.PanelRotation;
import dev.engine_room.flywheel.lib.transform.Affine;
import net.createmod.catnip.render.SuperByteBuffer;
import net.createmod.catnip.render.ShadeSeparatingSuperByteBuffer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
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
        long pos = board.getBlockPos().asLong();
        PanelLod.PREFIXES.get().begin(pos);
        PanelLod.NATIVE.get().begin(pos);
    }

    @Inject(method = "renderSafe(Lcom/simibubi/create/content/logistics/factoryBoard/FactoryPanelBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V", at = @At("RETURN"))
    private void slopium$endBoard(CallbackInfo ci) {
        PanelLod.PREFIXES.get().end();
        PanelLod.NATIVE.get().end();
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
        boolean simplify = false;
        if (eligible) {
            var client = Minecraft.getInstance();
            var eye = client.gameRenderer.getMainCamera().getPosition();
            var from = connection.from.pos();
            var to = panel.blockEntity.getBlockPos();
            double radius = RenderBudget.radius(c.factoryConnectionDistance) + 2.0;
            double nearest = Math.min(to.distToCenterSqr(eye),from.distToCenterSqr(eye));
            boolean targeted = client.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                && (hit.getBlockPos().equals(from) || hit.getBlockPos().equals(to));
            skip = !targeted && nearest > radius * radius;
            simplify = !targeted && nearest > FactoryDetailControl.DETAIL * FactoryDetailControl.DETAIL;
        }
        dev.slopium.client.Telemetry.panelPath(skip);
        if (!skip && simplify && c.panelLod
                && dev.slopium.visibility.PanelLod.line(panel,connection,pose,buffers,light)) {
            dev.slopium.client.Telemetry.panelPathEnd();
            ci.cancel(); return;
        }
        if (skip) {
            if (c.diagnostics) SlopiumStats.factoryPathsSkipped++;
            ci.cancel();
        }
    }
    // Create rotates the same native mesh three times per half-block. Cache only
    // these rigid transforms. The per-segment translation and material stay native.
    @WrapOperation(method="renderPath", at=@At(value="INVOKE",
        target="Lnet/createmod/catnip/render/SuperByteBuffer;rotateCentered(FLnet/minecraft/core/Direction;)Ldev/engine_room/flywheel/lib/transform/Affine;"), require=0)
    private static Affine<?> slopium$rotate(SuperByteBuffer buffer, float radians, Direction direction,
                                            Operation<Affine<?>> original) {
        if (buffer.getClass() != ShadeSeparatingSuperByteBuffer.class || !SlopiumConfig.get().enabled)
            return original.call(buffer,radians,direction);
        var pose = buffer.getTransforms().last();
        var rotation = ((PanelRotation.Buffer)buffer).slopium$nextRotation();
        if (rotation.apply(pose, radians, direction.ordinal())) return buffer;
        var result = original.call(buffer,radians,direction);
        if (result == buffer && pose == buffer.getTransforms().last()) rotation.remember(pose);
        return result;
    }

    // Advance the original Create loop past identical segments only. Leave its
    // arrows, UV shifts, tint, lighting and all turns to the native renderer.
    @ModifyVariable(method="renderPath", at=@At("STORE"), index=22, require=0)
    private static int slopium$sharedStart(int start, @Local(argsOnly=true) FactoryPanelBehaviour panel,
            @Local(name="path") java.util.List<Direction> path,
            @Local(name="sbe") FactoryPanelSupportBehaviour support,
            @Local(argsOnly=true) FactoryPanelConnection connection,
            @Local(name="currentX") LocalFloatRef x, @Local(name="currentZ") LocalFloatRef z) {
        var c = SlopiumConfig.get();
        if (start != 0 || !c.enabled || !c.panelLod || !c.factoryConnectionRange
                || support != null || path.isEmpty()
                || !(panel.blockEntity instanceof FactoryPanelBlockEntity board)
                || !FactoryDetailControl.eligibleLine(board)) return start;
        Direction first = path.getFirst();
        int length = 1;
        while (length < path.size() && path.get(length) == first) length++;
        int covered = PanelLod.NATIVE.get().covered(board.getBlockPos().asLong(),
            panel.slot.ordinal(), first.ordinal(), length,
            // The same slot shares light, tint and glow within renderSafe.
            // Success is the only link-specific input to its flash colour and height.
            connection.success ? 1L : 0L);
        if (covered > 0) {
            x.set(first.getStepX() * covered * .5f);
            z.set(first.getStepZ() * covered * .5f);
        }
        dev.slopium.client.Telemetry.panelRuns(path.size(), path.size() - covered);
        return covered;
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
