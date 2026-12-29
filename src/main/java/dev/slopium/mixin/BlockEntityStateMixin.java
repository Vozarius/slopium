package dev.slopium.mixin;

import dev.slopium.visibility.TickGate;
import dev.slopium.visibility.TrackedBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BlockEntity.class)
public abstract class BlockEntityStateMixin implements TrackedBlockEntity {
    @Unique private TickGate slopium$gate;
    @Unique private dev.slopium.visibility.VisibilityPool.Handle slopium$visibility;
    @Override public dev.slopium.visibility.VisibilityPool.Handle slopium$visibility() {
        if(slopium$visibility==null)slopium$visibility=new dev.slopium.visibility.VisibilityPool.Handle(
            net.minecraft.world.phys.Vec3.atCenterOf(((BlockEntity)(Object)this).getBlockPos()));
        return slopium$visibility;
    }
    @Override public TickGate slopium$tickGate() {
        if (slopium$gate == null) slopium$gate = new TickGate();
        return slopium$gate;
    }
    @Override public void slopium$resetHiddenState() {
        if (slopium$gate != null) slopium$gate.resetHidden();
    }
}
