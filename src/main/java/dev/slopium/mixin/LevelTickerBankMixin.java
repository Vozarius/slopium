package dev.slopium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.slopium.visibility.CreateDistanceControl;
import dev.slopium.visibility.ScheduledTicker;
import dev.slopium.visibility.TickCursor;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Level.class)
abstract class LevelTickerBankMixin {
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method="<init>",require=0,
        at=@At(value="INVOKE",ordinal=0,target="Lcom/google/common/collect/Lists;newArrayList()Ljava/util/ArrayList;"))
    private java.util.ArrayList<?> slopium$watch(java.util.ArrayList<?> original) {
        return (Object)this instanceof ClientLevel && original.getClass()==java.util.ArrayList.class && original.isEmpty()
                ? new dev.slopium.visibility.TickerList<>() : original;
    }

    @WrapOperation(method="tickBlockEntities", require=0, at=@At(value="INVOKE",
        target="Ljava/util/List;iterator()Ljava/util/Iterator;"))
    private Iterator<TickingBlockEntity> slopium$ready(List<TickingBlockEntity> list,
            Operation<Iterator<TickingBlockEntity>> original) {
        var it=original.call(list);
        if(!((Object)this instanceof ClientLevel world) || !dev.slopium.client.Slopium.createAvailable()
                || !CreateDistanceControl.bankActive(world)
                || !world.tickRateManager().runsNormally()) return it;
        if (dev.slopium.client.SlopiumConfig.get().linearTicks) {
            var index=dev.slopium.visibility.TickIndex.begin(list.size());
            if(list instanceof dev.slopium.visibility.TickerList<TickingBlockEntity> tracked && tracked.tracked()
                    && dev.slopium.client.SlopiumConfig.get().wakeQueue)
                return index.cursor(tracked);
            return new TickCursor<>(it,index::asleep);
        }
        return new TickCursor<>(it, t->t instanceof ScheduledTicker scheduled && scheduled.slopium$asleep());
    }
}
