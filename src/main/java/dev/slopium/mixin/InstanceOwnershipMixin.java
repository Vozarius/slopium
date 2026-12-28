package dev.slopium.mixin;

import dev.slopium.visibility.InstanceOwnership;
import dev.slopium.visibility.OwnedInstances;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(targets="dev.engine_room.flywheel.backend.engine.InstanceHandleImpl", remap=false)
public abstract class InstanceOwnershipMixin implements InstanceOwnership {
    @Unique private volatile OwnedInstances slopium$owner;
    @Unique private volatile boolean slopium$hidden;
    public OwnedInstances slopium$owner() { return slopium$owner; }
    public void slopium$owner(OwnedInstances owner) { slopium$owner=owner; }
    public boolean slopium$hidden() { return slopium$hidden; }
    public void slopium$hidden(boolean hidden) { slopium$hidden=hidden; }
    @org.spongepowered.asm.mixin.injection.Inject(method="setDeleted",at=@org.spongepowered.asm.mixin.injection.At("RETURN"))
    private void slopium$deleted(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        var owner=slopium$owner;
        if(owner==null)return;
        owner.release((dev.engine_room.flywheel.api.instance.InstanceHandle)(Object)this);
        slopium$owner=null;
        slopium$hidden=false;
    }
}
