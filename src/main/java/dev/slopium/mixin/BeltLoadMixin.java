package dev.slopium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltRenderer;
import dev.slopium.client.SlopiumConfig;
import dev.slopium.client.SlopiumStats;
import dev.slopium.visibility.ProcessedBlocks;
import dev.slopium.visibility.SableGuard;
import dev.slopium.visibility.VisibilityPool;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = BeltRenderer.class, remap = false)
public abstract class BeltLoadMixin {
    @WrapOperation(method = "renderItem", at = @At(value = "INVOKE",
        target = "Lcom/simibubi/create/content/kinetics/belt/BeltRenderer;shouldCullItem(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/level/Level;)Z"))
    private boolean slopium$hiddenLoad(BeltRenderer renderer, Vec3 item, Level level, Operation<Boolean> original,
                                       @Local(argsOnly = true) BeltBlockEntity belt) {
        if (original.call(renderer, item, level)) return true;
        var c = SlopiumConfig.get();
        if (!c.enabled || !c.occludeCreateRendering || belt.isVirtual() || !ProcessedBlocks.allows(belt)) return false;
        var mc = Minecraft.getInstance();
        if (!mc.isSameThread() || level == null || level != mc.level || !VisibilityPool.cameraReady()
                || SableGuard.protects(level, belt.getBlockPos())) return false;
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        if (SableGuard.protects(level, BlockPos.containing(eye)) || SableGuard.protects(level, BlockPos.containing(item)))
            return false;
        boolean hidden = VisibilityPool.hiddenLoad(item, eye, c.createRenderAnyBlock);
        if (hidden && c.diagnostics) SlopiumStats.wallCreateDrawsSkipped++;
        return hidden;
    }
}
