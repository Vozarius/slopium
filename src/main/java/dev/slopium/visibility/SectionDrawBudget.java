package dev.slopium.visibility;

import dev.slopium.client.SlopiumConfig;
import dev.slopium.client.SlopiumStats;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Test the live Sodium list before per-object render hooks. No saved bounds,
 * no centre-only rejection, no mutation of the renderer's arrays. */
public final class SectionDrawBudget {
    private SectionDrawBudget() {}
    public static long sections, entries, globalEntries;

    public static BlockEntity[] filter(BlockEntity[] list, double x, double y, double z,
                                       BlockEntityRenderDispatcher dispatcher) {
        if (list == null || list.length < 4) return list;
        var c = SlopiumConfig.get();
        if (!c.enabled || !c.limitBlockEntityRendering || !SableGuard.columnBounds()) return list;
        var first = list[0];
        var level = first.getLevel();
        var pos = first.getBlockPos();
        if (level == null || level != net.minecraft.client.Minecraft.getInstance().level
            || SableGuard.protects(level,pos)) return list;
        int radius = RenderBudget.radius(c.blockEntityRenderDistance);
        // Near sections almost always need the individual path.
        if (Math.abs((pos.getX() & ~15) + 8 - x) <= radius + 8
                && Math.abs((pos.getY() & ~15) + 8 - y) <= radius + 8
                && Math.abs((pos.getZ() & ~15) + 8 - z) <= radius + 8) return list;
        for (var be : list) {
            var p = be.getBlockPos();
            if (be.getLevel() != level || ((p.getX() ^ pos.getX()) >> 4) != 0
                    || ((p.getZ() ^ pos.getZ()) >> 4) != 0) return list;
            var renderer = dispatcher.getRenderer(be);
            if (renderer == null || !RenderBudget.outside(renderer.getRenderBoundingBox(be),x,y,z,radius))
                return list;
        }
        if (c.diagnostics) {
            sections++;
            entries += list.length;
            SlopiumStats.blockEntityDrawsSkipped += list.length;
        }
        return null;
    }
}
