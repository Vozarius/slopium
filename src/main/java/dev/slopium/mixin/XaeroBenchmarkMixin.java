package dev.slopium.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.slopium.client.SlopiumConfig;
import dev.slopium.client.SlopiumStats;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "xaero.map.graphics.TextureUploader")
public abstract class XaeroBenchmarkMixin {
    // Observe the existing drain only. Never insert an extra GPU synchronization.
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method="uploadTextures",
        at=@At(value="INVOKE", target="Lorg/lwjgl/opengl/GL11;glFinish()V"), require=0)
    private void slopium$measureDrain(com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        long start = dev.slopium.client.Telemetry.renderTimer();
        original.call();
        dev.slopium.client.Telemetry.mapDrain(start);
    }

    // Only the two measurement guards in uploadTextures, NOT requestUpload's scheduling estimates.
    // Existing benchmark state is untouched; toggling off resumes accurate GPU measurements.
    @ModifyExpressionValue(method = "uploadTextures", at = @At(value = "INVOKE",
        target = "Lxaero/map/graphics/TextureUploadBenchmark;isFinished(I)Z"), require = 0)
    private boolean slopium$measurementFinished(boolean original) {
        var c = SlopiumConfig.get();
        if (!original && c.enabled && c.pauseXaeroBenchmark) {
            if (c.diagnostics) SlopiumStats.xaeroMeasurementGuardsSkipped++;
            return true;
        }
        return original;
    }
}
