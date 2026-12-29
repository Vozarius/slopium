package dev.slopium.factory.mixin;

import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.slopium.factory.UploadTrial;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Benchmark only. Wall time of format setup, binding and vertex upload on the render thread. */
@Mixin(VertexBuffer.class)
public abstract class UploadTimerMixin {
    @Inject(method="uploadVertexBuffer", at=@At("HEAD"))
    private void factory$startUpload(CallbackInfoReturnable<VertexFormat> ci) { UploadTrial.beginUpload(); }

    @Inject(method="uploadVertexBuffer", at=@At("RETURN"))
    private void factory$endUpload(CallbackInfoReturnable<VertexFormat> ci) { UploadTrial.endUpload(); }
}
