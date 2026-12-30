package dev.slopium.visibility;

import dev.slopium.client.SlopiumConfig;
import dev.slopium.client.SlopiumStats;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Test the live Sodium list before per-object render hooks. No saved bounds,
 * no centre-only rejection, no mutation of the renderer's arrays. */
public final class SectionDrawBudget {
    private SectionDrawBudget() {}
    public static long sections, entries, globalEntries, planeHits, filterNanos;

    // One separating plane for the list. Validate every current box, including
    // remote endpoints. No assumptions about the origin or lifetime of a mesh.
    static int plane(double dx, double dy, double dz, double radius) {
        double largest = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        if (!(largest > radius + 8)) return 0;
        if (largest == Math.abs(dx)) return dx > 0 ? 1 : -1;
        if (largest == Math.abs(dz)) return dz > 0 ? 3 : -3;
        return dy > 0 ? 2 : -2;
    }

    static boolean beyond(net.minecraft.world.phys.AABB box, int plane, double x, double y, double z, double radius) {
        return switch (plane) {
            case 1 -> box.minX - x > radius;
            case -1 -> x - box.maxX > radius;
            case 2 -> box.minY - y > radius;
            case -2 -> y - box.maxY > radius;
            case 3 -> box.minZ - z > radius;
            case -3 -> z - box.maxZ > radius;
            default -> false;
        };
    }

    public static BlockEntity[] filter(BlockEntity[] list, double x, double y, double z,
                                       BlockEntityRenderDispatcher dispatcher) {
        if (list == null || list.length < 4) return list;
        var c = SlopiumConfig.get();
        if (!c.enabled || !c.limitBlockEntityRendering || !SableGuard.columnBounds()) return list;
        long start = c.diagnostics ? dev.slopium.client.Telemetry.renderTimer() : 0;
        try {
            return distant(list, x, y, z, dispatcher, c);
        } finally {
            if (start != 0) filterNanos += System.nanoTime() - start;
        }
    }

    private static BlockEntity[] distant(BlockEntity[] list, double x, double y, double z,
            BlockEntityRenderDispatcher dispatcher, SlopiumConfig c) {
        var first = list[0];
        var level = first.getLevel();
        var pos = first.getBlockPos();
        if (level == null || level != net.minecraft.client.Minecraft.getInstance().level
            || SableGuard.protects(level,pos)) return list;
        int radius = RenderBudget.radius(c.blockEntityRenderDistance);
        // Near sections almost always need the individual path.
        int axis = plane((pos.getX() & ~15) + 8 - x, (pos.getY() & ~15) + 8 - y,
            (pos.getZ() & ~15) + 8 - z, radius);
        if (axis == 0) return list;
        if (!c.groupBounds) axis = 0;
        net.minecraft.world.level.block.entity.BlockEntityType<?> last = null;
        net.minecraft.client.renderer.blockentity.BlockEntityRenderer<BlockEntity> renderer = null;
        int hits = 0;
        for (var be : list) {
            var p = be.getBlockPos();
            if (be.getLevel() != level || ((p.getX() ^ pos.getX()) >> 4) != 0
                    || ((p.getZ() ^ pos.getZ()) >> 4) != 0) return list;
            // Vanilla dispatch is a lookup by block entity type. Never retain it across calls.
            if (axis == 0 || last != be.getType()) {
                renderer = dispatcher.getRenderer(be);
                if (renderer == null) return list;
                last = be.getType();
            }
            var box = renderer.getRenderBoundingBox(be);
            if (axis != 0 && beyond(box,axis,x,y,z,radius)) hits++;
            else if (!RenderBudget.outside(box,x,y,z,radius)) return list;
        }
        if (c.diagnostics) {
            planeHits += hits;
            sections++;
            entries += list.length;
            SlopiumStats.blockEntityDrawsSkipped += list.length;
        }
        return null;
    }
}
