package dev.slopium.mixin;

import dev.slopium.client.Slopium;
import dev.slopium.client.SlopiumConfig;
import dev.slopium.visibility.CreateTickControl;
import dev.slopium.visibility.CreateFreezeControl;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
public abstract class BoundTickingBlockEntityMixin implements dev.slopium.visibility.FixedClientTicker {
    @Override public BlockEntity slopium$clientOwner() {
        return slopium$create && blockEntity.getLevel() != null && blockEntity.getLevel().isClientSide
            ? blockEntity : null;
    }

    @Override public net.minecraft.core.BlockPos slopium$fixedPosition() {
        if (blockEntity.getLevel() == null || !blockEntity.getLevel().isClientSide
                || blockEntity.getBlockPos().getClass() != net.minecraft.core.BlockPos.class
                || !dev.slopium.visibility.FixedClientTicker.VANILLA_POSITION.get(blockEntity.getClass())
                || (slopium$create && CreateFreezeControl.virtual(blockEntity))
                || dev.slopium.visibility.SableGuard.protects(blockEntity.getLevel(),blockEntity.getBlockPos())) return null;
        return blockEntity.getBlockPos();
    }

    @Shadow @Final private BlockEntity blockEntity;
    @Unique private boolean slopium$eligible;
    @Unique private boolean slopium$create;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void slopium$classifyOnce(CallbackInfo ci) {
        // Chunk promotion also constructs these wrappers on the integrated server.
        if (blockEntity.getLevel() != null && !blockEntity.getLevel().isClientSide) return;
        slopium$create = Slopium.createAvailable() && CreateFreezeControl.isCandidate(blockEntity);
        slopium$eligible = slopium$create && CreateTickControl.isCandidate(blockEntity);
    }

    @Unique private BlockState slopium$validState;
    @Unique private Object slopium$validSet;

    // NeoForge 21.1.242: the base implementation is validBlocks.contains(state.getBlock()).
    // Always read the current state from the chunk. Never memoize a failure, an
    // overridable type, a mutable set, or a call from the integrated server.
    @WrapOperation(method="tick", at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/block/entity/BlockEntityType;isValid(Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean slopium$validate(BlockEntityType<?> type, BlockState state, Operation<Boolean> original) {
        if (blockEntity.getLevel() == null || !blockEntity.getLevel().isClientSide
                || type.getClass() != BlockEntityType.class || !SlopiumConfig.get().enabled)
            return original.call(type,state);
        var blocks = ((BlockEntityTypeBlocksAccess)(Object)type).slopium$blocks();
        if (state == slopium$validState && blocks == slopium$validSet) return true;
        boolean valid = original.call(type,state);
        if (valid && blocks instanceof com.google.common.collect.ImmutableSet<?>) {
            slopium$validSet = blocks;
            slopium$validState = state;
        }
        return valid;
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
        return !slopium$eligible || !config.throttleHiddenCreate || !Slopium.createTickIntegrationAvailable()
            || !CreateTickControl.skipEligible(blockEntity, config);
    }

    @Inject(method="tick",at=@At(value="INVOKE",target=
        "Lnet/minecraft/world/level/block/entity/BlockEntityTicker;tick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)V"),require=0)
    private void slopium$beforeCall(CallbackInfo ci) {
        dev.slopium.client.FrameProbe.enter(blockEntity,true);
    }
    @Inject(method="tick",at=@At(value="INVOKE",shift=At.Shift.AFTER,target=
        "Lnet/minecraft/world/level/block/entity/BlockEntityTicker;tick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)V"),require=0)
    private void slopium$afterCall(CallbackInfo ci) {dev.slopium.client.FrameProbe.leave();}
}
