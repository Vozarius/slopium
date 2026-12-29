package dev.slopium.visibility;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** One policy and one blocker. Never infer a solid wall from the outline of disjoint shapes. */
final class ModelProof {
    private BlockPos blocker;
    private long generation, version;
    private static final List<AABB> CUBE=List.of(new AABB(0,0,0,1,1,1));
    private List<AABB> boxes;
    private Vec3 eye;
    private AABB bounds;
    private boolean result;
    private int slices;
    // Three 3x3 planes. Neighbour states are read lazily, then only after a local geometry edit.
    private int known, solid;

    boolean covers(ClientLevel world, BlockPos pos, Vec3 camera, AABB target, boolean any) {
        long gen = VisibilityGeometry.generation();
        long rev = VisibilityGeometry.version(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        if (!pos.equals(blocker) || generation != gen || version != rev) {
            var shape = OccluderShapes.volume(world.getBlockState(pos), world, pos, any);
            boolean full = Block.isShapeFullBlock(shape);
            boxes = full ? CUBE : shape.toAabbs();
            slices = full ? 7 : 0;
            if (any && !full && boxes.size() <= 16)
                for(int axis=0;axis<3;axis++) if(WindowPlane.solidSlice(shape,axis)) slices|=1<<axis;
            known = solid = 0;
            generation = gen;
            version = rev;
            blocker = pos;
            eye = null;
        }
        if (camera.equals(eye) && target.equals(bounds)) return result;
        eye = camera;
        bounds = target;
        result = false;
        if (boxes.size() > 16) return false;
        double x = pos.getX(), y = pos.getY(), z = pos.getZ();
        double ex = eye.x-x, ey = eye.y-y, ez = eye.z-z;
        double x0 = bounds.minX-x, y0 = bounds.minY-y, z0 = bounds.minZ-z;
        double x1 = bounds.maxX-x, y1 = bounds.maxY-y, z1 = bounds.maxZ-z;
        for (var b : boxes) {
            if (BlockShadow.covers(b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ,
                    x0,y0,z0,x1,y1,z1,ex,ey,ez)) return result = true;
        }
        if (slices == 0 || bounds.contains(eye)) return false;
        // Every cell must cover the same continuous plane, even across thin pane seams.
        return result = plane(world, any, 0, BlockShadow.slice(ex,ey,ez,x0,y0,z0,x1,y1,z1))
            || plane(world, any, 1, BlockShadow.slice(ey,ez,ex,y0,z0,x0,y1,z1,x1))
            || plane(world, any, 2, BlockShadow.slice(ez,ex,ey,z0,x0,y0,z1,x1,y1));
    }

    private boolean plane(ClientLevel world, boolean any, int axis, int cells) {
        if ((slices & (1<<axis)) == 0 || (cells & 16) == 0) return false;
        int required = (cells & ~16) << (axis * 9);
        if ((required & known & ~solid) != 0) return false;
        for (int pending = required & ~known; pending != 0; pending &= pending - 1) {
            int bit = Integer.lowestOneBit(pending);
            int i = Integer.numberOfTrailingZeros(bit) % 9;
            int u = i % 3 - 1, v = i / 3 - 1;
            var neighbour = switch (axis) {
                case 0 -> blocker.offset(0,u,v);
                case 1 -> blocker.offset(v,0,u);
                default -> blocker.offset(u,v,0);
            };
            if (!world.hasChunkAt(neighbour) || SableGuard.protects(world, neighbour)) return false;
            var shape = OccluderShapes.volume(world.getBlockState(neighbour),world,neighbour,any);
            known |= bit;
            if (!(any ? WindowPlane.solidSlice(shape,axis) : Block.isShapeFullBlock(shape))) return false;
            solid |= bit;
        }
        return true;
    }
}
