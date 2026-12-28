package dev.slopium.mixin;

import dev.slopium.client.Telemetry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="xaero.map.MapProcessor", remap=false)
public abstract class XaeroMapTimingMixin {
    @Inject(method="onRenderProcess", at=@At("HEAD"), require=0)
    private void slopium$mapStart(CallbackInfo ci) { Telemetry.mapWork(true); }
    @Inject(method="onRenderProcess", at=@At("RETURN"), require=0)
    private void slopium$mapEnd(CallbackInfo ci) { Telemetry.mapWork(false); }
}
