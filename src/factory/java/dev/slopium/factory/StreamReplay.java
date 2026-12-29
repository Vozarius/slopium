package dev.slopium.factory;

import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.lwjgl.system.MemoryUtil;
import static org.lwjgl.opengl.GL15C.*;

/** Test fixture only. Read back complete batches after all timing windows. */
final class StreamReplay {
    static void verify() throws ReflectiveOperationException {
        var stream = Class.forName("dev.slopium.client.GeometryStream");
        var release = stream.getMethod("release");
        var upload = BufferUploader.class.getDeclaredMethod("upload",MeshData.class);
        upload.setAccessible(true);
        var slots = new VertexBuffer[3];
        release.invoke(null);
        int checked = 0;
        try (var bytes = new ByteBufferBuilder(16384)) {
            for (int pass=0; pass<10; pass++) {
                int count = 64 + (pass%4)*16;
                var builder = new BufferBuilder(bytes,VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
                for (int j=0; j<count; j++)
                    builder.addVertex(j,pass,1).setColor(255, j, pass, 255);
                var mesh=builder.buildOrThrow();
                byte[] expected = new byte[mesh.vertexBuffer().remaining()];
                mesh.vertexBuffer().get(expected);
                var current = (VertexBuffer)upload.invoke(null,mesh);
                int slot = pass%3;
                if (pass < 3) {
                    if (Arrays.asList(slots).contains(current)) throw new AssertionError("Premature VBO reuse");
                    slots[slot] = current;
                } else if (current != slots[slot]) throw new AssertionError("VBO sequence mismatch");
                ByteBuffer readback = MemoryUtil.memAlloc(expected.length);
                try {
                    glGetBufferSubData(GL_ARRAY_BUFFER,0L,readback);
                    if (!readback.equals(ByteBuffer.wrap(expected))) throw new AssertionError("Vertex data mismatch");
                    checked += expected.length;
                } finally { MemoryUtil.memFree(readback); }
            }
        } finally { release.invoke(null); }
        for (var buffer : slots) if (!buffer.isInvalid()) throw new AssertionError("Stream not released");
        LogUtils.getLogger().info("FACTORY dynamic buffers rotated, {} bytes matched, release verified",checked);
    }
}
