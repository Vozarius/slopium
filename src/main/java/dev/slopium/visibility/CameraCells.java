package dev.slopium.visibility;

import java.util.HashMap;
import net.minecraft.world.phys.AABB;
import net.minecraft.client.renderer.culling.Frustum;
import dev.slopium.client.SlopiumStats;

/** Render-thread index over the existing visibility pool. No world scans. */
final class CameraCells {
    private final HashMap<Key, Cell> cells = new HashMap<>();
    private record Key(int x, int y, int z) {}

    static final class Cell {
        final Key key;
        final AABB box;
        int members;
        long revision = Long.MIN_VALUE;
        boolean outside;
        Cell(Key key) {
            this.key = key;
            // 8-block cells padded to include ordinary inflated block bounds at edges.
            box = new AABB(key.x-1, key.y-1, key.z-1, key.x+9, key.y+9, key.z+9);
        }
        boolean contains(AABB b) {
            return b.minX >= box.minX && b.minY >= box.minY && b.minZ >= box.minZ
                && b.maxX <= box.maxX && b.maxY <= box.maxY && b.maxZ <= box.maxZ;
        }
        boolean excludes(AABB bounds, Frustum frustum, long camera, boolean diagnostics) {
            if (members < 4 || !contains(bounds)) return false;
            if (revision != camera) {
                outside = !frustum.isVisible(box);
                revision = camera;
                if (diagnostics) SlopiumStats.cellTests++;
            }
            if (outside && diagnostics) SlopiumStats.cellSkips++;
            return outside;
        }
    }

    Cell join(int x, int y, int z) {
        Cell cell = cells.computeIfAbsent(new Key(x & ~7, y & ~7, z & ~7), Cell::new);
        cell.members++;
        return cell;
    }
    void leave(Cell cell) {
        if (--cell.members == 0) cells.remove(cell.key, cell);
    }
    void clear() { cells.clear(); }
}
