package dev.slopium.mixin;

import com.kipti.bnb.content.kinetics.cogwheel_chain.behaviour.CogwheelChainBehaviour;
import com.simibubi.create.content.processing.burner.ScrollTransformedInstance;
import dev.slopium.client.SlopiumConfig;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="com.kipti.bnb.content.kinetics.cogwheel_chain.behaviour.CogwheelChainBehaviourVisual",priority=1200,remap=false)
abstract class EmptyChainMixin {
    @Shadow @Final private CogwheelChainBehaviour cogwheelChainBehaviour;
    @Shadow private ScrollTransformedInstance chainInstance;
    @Shadow private int chainSignature;

    // Run before Tracks enqueues the same absent geometry from every Flywheel worker.
    // The first update after a disconnect must still destroy the instance.
    @Inject(method="update",at=@At("HEAD"),cancellable=true,require=0,order=850)
    private void slopium$empty(float partial,CallbackInfo ci) {
        if(chainInstance!=null || chainSignature!=Integer.MIN_VALUE ||
                cogwheelChainBehaviour.getControlledChain()!=null || cogwheelChainBehaviour.getControllerOffset()!=null) return;
        var c=SlopiumConfig.get();
        if(c.enabled && c.emptyChains) ci.cancel();
    }
}
