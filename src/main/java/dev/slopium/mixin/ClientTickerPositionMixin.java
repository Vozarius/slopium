package dev.slopium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.slopium.visibility.FixedClientTicker;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="net.minecraft.world.level.chunk.LevelChunk$RebindableTickingBlockEntityWrapper")
public abstract class ClientTickerPositionMixin implements dev.slopium.visibility.ScheduledTicker {
    @org.spongepowered.asm.mixin.Shadow private TickingBlockEntity ticker;
    @Unique private BlockPos slopium$fixed;
    @Unique private BlockEntity slopium$owner;
    @Unique private dev.slopium.visibility.TickGate slopium$gate;

    // Vanilla stores a final immutable BlockPos. Invalidate even on the null ticker.
    @Inject(method={"<init>","rebind"},at=@At("RETURN"))
    private void slopium$bind(CallbackInfo ci) {
        if(slopium$gate!=null) slopium$gate.cancelAppointment();
        FixedClientTicker bound = ticker instanceof FixedClientTicker fixed ? fixed : null;
        slopium$owner = bound == null ? null : bound.slopium$clientOwner();
        slopium$fixed = bound == null ? null : bound.slopium$fixedPosition();
        slopium$gate = slopium$fixed == null || slopium$owner == null ? null :
            ((dev.slopium.visibility.TrackedBlockEntity)slopium$owner).slopium$tickGate();
    }

    @Override public boolean slopium$asleep() {
        return slopium$gate!=null && dev.slopium.visibility.CreateDistanceControl.asleep(slopium$owner,slopium$fixed,slopium$gate);
    }

    // After vanilla removal, tick-rate and world checks, including outer mod hooks.
    // Avoid dispatch through BoundTickingBlockEntity on an already deferred slot.
    @WrapWithCondition(method="tick", at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/block/entity/TickingBlockEntity;tick()V"))
    private boolean slopium$due(TickingBlockEntity ticker) {
        return slopium$owner == null || !dev.slopium.visibility.CreateDistanceControl.defer(this,slopium$owner,slopium$fixed,slopium$gate);
    }

    @WrapOperation(method="getPos",at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/block/entity/TickingBlockEntity;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos slopium$position(TickingBlockEntity ticker, Operation<BlockPos> original) {
        // BoundTickingBlockEntity.getPos() delegates to its final owner.
        // Keep dynamic accessors live without chasing the bound ticker again.
        if ((slopium$owner!=null || slopium$fixed!=null) && dev.slopium.client.SlopiumConfig.get().enabled)
            return slopium$fixed!=null ? slopium$fixed : slopium$owner.getBlockPos();
        return original.call(ticker);
    }
}
