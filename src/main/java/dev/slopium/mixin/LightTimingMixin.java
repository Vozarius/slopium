package dev.slopium.mixin;

import dev.slopium.client.Telemetry;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightTexture.class)
public abstract class LightTimingMixin {
    @Inject(method="updateLightTexture", at=@At("HEAD"))
    private void slopium$begin(float partial, CallbackInfo ci) { Telemetry.lightUpdate(true); }

    @Inject(method="updateLightTexture", at=@At("RETURN"))
    private void slopium$end(float partial, CallbackInfo ci) { Telemetry.lightUpdate(false); }
}
