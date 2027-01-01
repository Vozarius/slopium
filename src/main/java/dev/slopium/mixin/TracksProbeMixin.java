package dev.slopium.mixin;

import com.kipti.bnb.content.kinetics.cogwheel_chain.behaviour.CogwheelChainBehaviour;
import com.llamalad7.mixinextras.sugar.Local;
import dev.slopium.client.FrameProbe;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Pseudo
@Mixin(targets="dev.qwxon.bitsntracks.client.BntChainRenderDecisions",remap=false)
abstract class TracksProbeMixin {
    @Inject(method="onRenderFrame",at=@At("HEAD"),require=0)
    private static void slopium$begin(CallbackInfo ci){FrameProbe.tracks(true);}
    @Inject(method="onRenderFrame",at=@At("RETURN"),require=0)
    private static void slopium$end(CallbackInfo ci){FrameProbe.tracks(false);}
    @Inject(method="refresh",at=@At("RETURN"),require=0)
    private static void slopium$refreshed(CallbackInfoReturnable<Integer> cir){FrameProbe.refreshed();}
    @Inject(method="refresh",at=@At("HEAD"),require=0)
    private static void slopium$refresh(CallbackInfoReturnable<Integer> cir,
            @Local(argsOnly=true) CogwheelChainBehaviour behaviour) {
        if(FrameProbe.refreshing() && behaviour!=null)
            FrameProbe.owner(behaviour.blockEntity,behaviour.getControlledChain()==null && behaviour.getControllerOffset()==null);
    }
}
