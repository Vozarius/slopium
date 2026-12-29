package dev.slopium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.slopium.visibility.FixedClientTicker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="net.minecraft.world.level.chunk.LevelChunk$RebindableTickingBlockEntityWrapper")
public abstract class ClientTickerPositionMixin {
    @Unique private BlockPos slopium$fixed;

    // Vanilla stores a final immutable BlockPos. Invalidate even on the null ticker.
    @Inject(method={"<init>","rebind"},at=@At("RETURN"))
    private void slopium$bind(TickingBlockEntity ticker, CallbackInfo ci) {
        slopium$fixed = ticker instanceof FixedClientTicker fixed ? fixed.slopium$fixedPosition() : null;
    }

    @WrapOperation(method="getPos",at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/block/entity/TickingBlockEntity;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos slopium$position(TickingBlockEntity ticker, Operation<BlockPos> original) {
        return slopium$fixed != null && dev.slopium.client.SlopiumConfig.get().enabled
            ? slopium$fixed : original.call(ticker);
    }
}
