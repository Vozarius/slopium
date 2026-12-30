package dev.slopium.mixin;

import dev.slopium.visibility.DistantMesh;
import java.nio.ByteBuffer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="com.seibel.distanthorizons.common.render.openGl.glObject.buffer.GLVertexBuffer", remap=false)
abstract class DistantBufferMixin implements DistantMesh.Source {
    @Unique private volatile DistantMesh slopium$mesh;
    @Override public DistantMesh slopium$mesh() { return slopium$mesh; }

    @Inject(method="uploadBuffer(Ljava/nio/ByteBuffer;ILcom/seibel/distanthorizons/api/enums/config/EDhApiGpuUploadMethod;I)V", at=@At("HEAD"), require=0)
    private void slopium$upload(ByteBuffer bytes,int vertices,@Coerce Object method,int max,CallbackInfo ci) {
        slopium$mesh=null;
        if(dev.slopium.client.SlopiumConfig.get().enabled && dev.slopium.client.SlopiumConfig.get().distantGeometry)
            slopium$mesh=DistantMesh.build(bytes,vertices);
    }
}
