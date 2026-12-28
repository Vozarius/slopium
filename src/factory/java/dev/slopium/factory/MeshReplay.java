package dev.slopium.factory;

import com.mojang.logging.LogUtils;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.api.vertex.VertexList;
import dev.engine_room.flywheel.backend.engine.MeshPool;
import dev.engine_room.flywheel.backend.engine.indirect.IndirectDrawManager;
import dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl;
import dev.engine_room.flywheel.lib.model.SimpleQuadMesh;
import dev.engine_room.flywheel.lib.vertex.FullVertexView;
import net.minecraft.client.Minecraft;
import org.lwjgl.system.MemoryUtil;
import java.util.ArrayList;
import java.util.Arrays;

/** After all FPS windows, compare the resident pool against Flywheel's writeAll.
 * Only scratch output is touched. No server, geometry or GPU buffer changes. */
final class MeshReplay {
    private record Sample(SimpleQuadMesh mesh, VertexList src, int first) {}

    static void measure(Minecraft mc) throws ReflectiveOperationException {
        var manager = (VisualizationManagerImpl)VisualizationManager.getOrThrow(mc.level);
        if (!(manager.getEngineImpl().drawManager() instanceof IndirectDrawManager draws)) return;
        var field = MeshPool.PooledMesh.class.getDeclaredField("mesh");
        var data = SimpleQuadMesh.class.getDeclaredField("vertexList");
        field.setAccessible(true);
        data.setAccessible(true);
        var samples = new ArrayList<Sample>();
        int count = 0;
        for (var entry : draws.meshPool().pooledMeshes()) {
            if (!(field.get(entry) instanceof SimpleQuadMesh mesh)) continue;
            if (mesh.vertexCount() <= 0 || mesh.vertexCount() > 1000000-count) continue;
            samples.add(new Sample(mesh, (VertexList)data.get(mesh),count));
            count += mesh.vertexCount();
        }
        if (count == 0) throw new AssertionError("Empty resident pool");
        var view = new FullVertexView();
        int bytes = Math.toIntExact(count * view.stride());
        var output = MemoryUtil.memCalloc(bytes);
        var raw = new long[15];
        var cached = new long[15];
        try {
            byte[] baseline = new byte[bytes];
            for (int round=-4; round<15; round++) {
                for (int step=0; step<2; step++) {
                    boolean direct = (round & 1) == step;
                    MemoryUtil.memSet(output,0);
                    long start = System.nanoTime();
                    for (var sample : samples) {
                        view.ptr(MemoryUtil.memAddress(output) + sample.first * view.stride());
                        view.vertexCount(sample.mesh.vertexCount());
                        if (direct) sample.src.writeAll(view);
                        else sample.mesh.write(view);
                    }
                    long duration = System.nanoTime()-start;
                    if (round>=0) (direct ? raw : cached)[round]=duration;
                    if (round == -4 && direct) output.get(0,baseline);
                    // Last byte per vertex is uninitialised alignment padding.
                    for (int i=0; i<bytes; i++) {
                        if (i%36!=35 && baseline[i]!=output.get(i)) throw new AssertionError("Mismatch at "+i);
                    }
                }
            }
        } finally { MemoryUtil.memFree(output); }
        Arrays.sort(raw);
        Arrays.sort(cached);
        LogUtils.getLogger().info("FACTORY replay meshes={} vertices={} directUs={} cachedUs={} output matched",
            samples.size(),count,raw[7]/1000,cached[7]/1000);
    }
}
