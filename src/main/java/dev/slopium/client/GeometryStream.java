package dev.slopium.client;

import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;

/** Render thread only. Keep the driver's implicit ordering, with independent
 * dynamic storage for successive draws. No borrowed buffers or mesh references. */
public final class GeometryStream {
    private GeometryStream() {}
    public static boolean enabled = true;
    private static final int FORMATS = 4;
    private static final VertexFormat[] formats = new VertexFormat[FORMATS];
    private static final VertexBuffer[] buffers = new VertexBuffer[FORMATS * 6];
    private static final int[] cursor = new int[FORMATS * 2];

    public static int bucket(long bytes) {
        if (bytes < 1024 || bytes > 1048576) return -1;
        return bytes <= 65536 ? 0 : 1;
    }

    public static VertexBuffer acquire(VertexFormat format, MeshData mesh) {
        if (!enabled || !SlopiumConfig.get().enabled || Minecraft.getInstance().level == null) return null;
        var state=mesh.drawState();
        int tier = bucket((long)state.vertexCount() * format.getVertexSize());
        if (tier < 0 || (long)state.indexCount()*state.indexType().bytes > 262144) return null;
        int i = 0;
        while (i < formats.length && formats[i] != null && formats[i] != format) i++;
        if (i == formats.length) return null;
        formats[i] = format;
        int group = i * 2 + tier;
        int slot = cursor[group];
        cursor[group] = slot == 2 ? 0 : slot + 1;
        int index = group * 3 + slot;
        if (buffers[index] == null) buffers[index] = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        return buffers[index];
    }

    public static void release() {
        if (formats[0] == null) return;
        BufferUploader.reset();
        for (int i=0; i<buffers.length; i++) {
            if (buffers[i] != null) buffers[i].close();
            buffers[i] = null;
        }
        java.util.Arrays.fill(formats,null);
        java.util.Arrays.fill(cursor,0);
    }
}
