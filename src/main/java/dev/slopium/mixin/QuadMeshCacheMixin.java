package dev.slopium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.engine_room.flywheel.api.vertex.MutableVertexList;
import dev.engine_room.flywheel.api.vertex.VertexList;
import dev.engine_room.flywheel.lib.model.SimpleQuadMesh;
import dev.engine_room.flywheel.lib.vertex.*;
import dev.slopium.client.SlopiumConfig;
import dev.slopium.visibility.PackedMeshCache;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = SimpleQuadMesh.class, remap = false)
public abstract class QuadMeshCacheMixin {
    @Unique private Object slopium$token;

    @WrapOperation(method="write", at=@At(value="INVOKE",
        target="Ldev/engine_room/flywheel/api/vertex/VertexList;writeAll(Ldev/engine_room/flywheel/api/vertex/MutableVertexList;)V"))
    private void slopium$pack(VertexList source, MutableVertexList target, Operation<Void> original) {
        // Equal layouts already use Flywheel's memcpy. Only cache deterministic
        // conversions of known concrete layouts into the full upload buffer.
        int n = source.vertexCount();
        if (n < 32 || n > 32768 || n != target.vertexCount() || target.getClass() != FullVertexView.class
            || !(source instanceof VertexView src) || (src.getClass() != NoOverlayVertexView.class
                && src.getClass() != PosTexNormalVertexView.class && src.getClass() != PosVertexView.class)
            || !RenderSystem.isOnRenderThread() || !SlopiumConfig.get().enabled) {
            original.call(source,target);
            return;
        }
        var dst = (VertexView)target;
        var cache = PackedMeshCache.INSTANCE;
        long start = System.nanoTime();
        if (slopium$token == null) slopium$token = new Object();
        // These views are borrowed only during writeAll. Retain heap copies only.
        var input = MemoryUtil.memByteBuffer(src.ptr(),Math.toIntExact(n * src.stride()));
        var output = MemoryUtil.memByteBuffer(dst.ptr(),Math.toIntExact(n * dst.stride()));
        if (cache.copy(slopium$token,input,output)) {
            cache.hitNanos += System.nanoTime()-start;
        } else {
            original.call(source,target);
            cache.remember(slopium$token,input,output);
            cache.missNanos += System.nanoTime()-start;
        }
        java.lang.ref.Reference.reachabilityFence(source);
        java.lang.ref.Reference.reachabilityFence(target);
    }
}
