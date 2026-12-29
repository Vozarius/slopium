package dev.slopium.mixin;

import dev.slopium.client.Slopium;
import dev.slopium.client.SlopiumConfig;
import dev.slopium.visibility.CreateTickControl;
import dev.slopium.visibility.CreateFreezeControl;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
public abstract class BoundTickingBlockEntityMixin implements dev.slopium.visibility.FixedClientTicker {
    @Override public net.minecraft.core.BlockPos slopium$fixedPosition() {
        if (!slopium$create || blockEntity.getLevel() == null || !blockEntity.getLevel().isClientSide
                || blockEntity.getBlockPos().getClass() != net.minecraft.core.BlockPos.class
                || !dev.slopium.visibility.FixedClientTicker.VANILLA_POSITION.get(blockEntity.getClass())
                || ((com.simibubi.create.foundation.blockEntity.SmartBlockEntity)blockEntity).isVirtual()
                || dev.slopium.visibility.SableGuard.protects(blockEntity.getLevel(),blockEntity.getBlockPos())) return null;
        return blockEntity.getBlockPos();
    }

    @Shadow @Final private BlockEntity blockEntity;
    @Unique private boolean slopium$eligible;
    @Unique private boolean slopium$create;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void slopium$classifyOnce(CallbackInfo ci) {
        slopium$create = Slopium.createAvailable() && CreateFreezeControl.isCandidate(blockEntity);
        slopium$eligible = Slopium.createTickIntegrationAvailable() && CreateTickControl.isCandidate(blockEntity);
    }

    // Reuse the existing guard: no cancellable CallbackInfo on every BE tick.
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/entity/BlockEntity;hasLevel()Z"))
    private boolean slopium$allowClientTick(boolean hasLevel) {
        if (!hasLevel || (!slopium$eligible && !slopium$create)) return hasLevel;
        if (blockEntity.getLevel() == null || !blockEntity.getLevel().isClientSide) return true;
        if (slopium$create) {
            int decision = dev.slopium.visibility.CreateDistanceControl.decision(blockEntity);
            if (decision >= 0) return decision == 0;
        }
        SlopiumConfig config = SlopiumConfig.get();
        if (!config.enabled || !(config.freezeCreateClientTicks || config.occludeCreateTicks
                || config.distanceCreateTicks || config.throttleHiddenCreate)) return true;
        if (!dev.slopium.visibility.ProcessedBlocks.allows(blockEntity)) return true;
        if (slopium$create && config.freezeCreateClientTicks && CreateFreezeControl.skipSelected(blockEntity, config.diagnostics)) return false;
        if (slopium$create && config.occludeCreateTicks) return !dev.slopium.visibility.CreateWallControl.skipTickSelected(blockEntity, config);
        if (slopium$create && config.distanceCreateTicks) return !dev.slopium.visibility.CreateDistanceControl.skipSelected(blockEntity, config);
        return !slopium$eligible || !config.throttleHiddenCreate || !CreateTickControl.skipEligible(blockEntity, config);
    }
}

