package dev.slopium.mixin;

import dev.slopium.visibility.DistantMesh;
import java.nio.ByteBuffer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** DH 3.5.0 only. Capture bounds while DH owns the upload bytes. */
@Pseudo
@Mixin(targets="com.seibel.distanthorizons.common.render.openGl.glObject.buffer.GLVertexBuffer", remap=false)
abstract class DistantRecordMixin implements DistantMesh.Source {
    @Unique private volatile DistantMesh slopium$records;
    @Override public DistantMesh slopium$mesh() { return slopium$records; }

    @Inject(method="uploadVertexBuffer(Ljava/nio/ByteBuffer;I)V", at=@At("HEAD"), require=0)
    private void slopium$reset(ByteBuffer src,int count,CallbackInfo ci) {
        slopium$records=null;
    }

    @Inject(method="uploadVertexBuffer(Ljava/nio/ByteBuffer;I)V", at=@At(value="INVOKE",
        target="Lcom/seibel/distanthorizons/common/render/openGl/glObject/buffer/GLVertexBuffer;uploadRecordTexture(Ljava/nio/ByteBuffer;)V"), require=0)
    private void slopium$index(ByteBuffer src,int count,CallbackInfo ci) {
        var config=dev.slopium.client.SlopiumConfig.get();
        if(config.enabled && config.distantGeometry) slopium$records=DistantMesh.records(src,count);
    }
}
