package dev.slopium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.*;
import dev.slopium.client.GeometryStream;
import dev.slopium.client.Telemetry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BufferUploader.class)
public abstract class GeometryStreamMixin {
    @Shadow private static void bindImmediateBuffer(VertexBuffer buffer) { throw new AssertionError(); }

    @WrapOperation(method="upload", at=@At(value="INVOKE",
        target="Lcom/mojang/blaze3d/vertex/BufferUploader;bindImmediateBuffer(Lcom/mojang/blaze3d/vertex/VertexFormat;)Lcom/mojang/blaze3d/vertex/VertexBuffer;"))
    private static VertexBuffer slopium$select(VertexFormat format, Operation<VertexBuffer> original, MeshData mesh) {
        var buffer = GeometryStream.acquire(format,mesh);
        if (buffer == null) return original.call(format);
        bindImmediateBuffer(buffer);
        return buffer;
    }

    @WrapOperation(method="upload", at=@At(value="INVOKE",
        target="Lcom/mojang/blaze3d/vertex/VertexBuffer;upload(Lcom/mojang/blaze3d/vertex/MeshData;)V"))
    private static void slopium$track(VertexBuffer buffer, MeshData data, Operation<Void> original) {
        long start = Telemetry.renderTimer();
        int bytes = start == 0 ? 0 : data.drawState().vertexCount() * data.drawState().format().getVertexSize();
        original.call(buffer,data);
        if (start != 0) Telemetry.vertexUpload(start,bytes);
    }
}
