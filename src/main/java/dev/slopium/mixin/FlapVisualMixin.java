package dev.slopium.mixin;

import com.simibubi.create.content.logistics.FlapStuffs;
import dev.slopium.client.SlopiumConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Each Create flap owns four transforms. Its pivot and common transform are final per visual. */
@Mixin(value = FlapStuffs.Visual.class, remap = false)
public abstract class FlapVisualMixin {
    @Unique private float slopium$angle = Float.NaN;

    @Inject(method = "update", at = @At("HEAD"), cancellable = true)
    private void slopium$skipUnchanged(float angle, CallbackInfo ci) {
        if (slopium$angle == angle && SlopiumConfig.get().enabled) ci.cancel();
    }

    @Inject(method = "update", at = @At("RETURN"))
    private void slopium$remember(float angle, CallbackInfo ci) {
        slopium$angle = angle;
    }
}
