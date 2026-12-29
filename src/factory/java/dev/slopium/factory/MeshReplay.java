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
 * The upload test creates scratch buffers after rendering. No changes to the server or world. */
final class MeshReplay {
    // A scratch buffer with no mesh. Exercise only transformations and reset,
    // including the fallback when an extra pose has been pushed.
    private static void verifyPanelReset() throws ReflectiveOperationException {
        var buffer = new net.createmod.catnip.render.ShadeSeparatingSuperByteBuffer(null, new int[0]);
        var segment = buffer.getClass().getMethod("slopium$nextRotation");
        var stack = buffer.getTransforms();
        for (int i=0; i<5; i++) {
            var top = stack.last();
            segment.invoke(buffer);
            if (i == 3) stack.pushPose();
            stack.translate(1,2,3);
            stack.mulPose(new org.joml.Quaternionf().rotateX(1.3f));
            buffer.reset();
            if (i == 1 && stack.last() != top) throw new AssertionError("Panel pose not reused");
            if (stack.clear() || !stack.last().pose().equals(new org.joml.Matrix4f())
                    || !stack.last().normal().equals(new org.joml.Matrix3f()))
                throw new AssertionError("Panel pose reset mismatch");
        }
        stack.popPose();
        if (!stack.clear()) throw new AssertionError("Unexpected panel stack depth");
        LogUtils.getLogger().info("FACTORY panel pose reuse and nested reset matched");
    }

    private static void verifyFilter() throws ReflectiveOperationException {
        var selection = Class.forName("dev.slopium.visibility.ProcessedBlocks");
        var allows = selection.getMethod("allows",net.minecraft.world.level.block.Block.class);
        var config = Class.forName("dev.slopium.client.SlopiumConfig").getMethod("get").invoke(null);
        var mode = config.getClass().getField("processedBlockMode").get(config);
        var ids = (java.util.List<?>)config.getClass().getField("processedBlockIds").get(config);
        var catalog = (java.util.List<?>)selection.getMethod("catalog").invoke(null);
        var accepted = new java.util.HashSet<String>();
        for (var entry : catalog) {
            var id = (String)entry.getClass().getMethod("id").invoke(entry);
            if (mode.toString().equals("ALL") || mode.toString().equals("WHITELIST") == ids.contains(id)) accepted.add(id);
        }
        var registry = net.minecraft.core.registries.BuiltInRegistries.BLOCK;
        for (var block : registry) {
            var key = registry.getKey(block).toString();
            if ((boolean)allows.invoke(null,block) != accepted.contains(key)) throw new AssertionError("Filter mismatch " + key);
        }
        if (accepted.isEmpty()) throw new AssertionError("Empty fixture selection");
        LogUtils.getLogger().info("FACTORY filter matched {} registered blocks, {} enabled",registry.size(),accepted.size());
    }

    private record Sample(SimpleQuadMesh mesh, VertexList src, int first) {}

    static void measure(Minecraft mc) throws ReflectiveOperationException {
        verifyPanelReset();
        verifyFilter();
        StreamReplay.verify();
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
