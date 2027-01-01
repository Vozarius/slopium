package dev.slopium.visibility;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.*;

/** Camera-facing cross section. Only cells covering the entire middle slab
 * participate. Project the whole model, never just its centre. Render thread. */
final class WindowPlane {
    private static final VoxelShape[] SLABS = {
        Shapes.box(.49,0,0,.51,1,1), Shapes.box(0,.49,0,1,.51,1), Shapes.box(0,0,.49,1,1,.51)
    };
    static boolean solidSlice(VoxelShape shape, int axis) {
        return Block.isShapeFullBlock(shape) || !shape.isEmpty()
            && !Shapes.joinIsNotEmpty(SLABS[axis], shape, BooleanOp.ONLY_FIRST);
    }

    private final int[] rows = new int[9];
    private BlockPos origin;
    private int axis;
    private long epoch;
    private boolean valid;
    private long generation;
    private final long[] versions = new long[4];

    // The 9x9 grid intersects at most four chunk columns. Changes elsewhere
    // must not force another full projection in an otherwise stationary view.
    private boolean changed(BlockPos pos,int a) {
        long gen=VisibilityGeometry.generation();
        boolean dirty=generation!=gen || !pos.equals(origin) || a!=axis;
        generation=gen;
        int rx=a==0 ? 0 : 4, rz=a==2 ? 0 : 4;
        int slot=0;
        for(int x=(pos.getX()-rx)>>4;x<=(pos.getX()+rx)>>4;x++)
            for(int z=(pos.getZ()-rz)>>4;z<=(pos.getZ()+rz)>>4;z++) {
                long v=VisibilityGeometry.version(net.minecraft.world.level.ChunkPos.asLong(x,z));
                if(v!=versions[slot]) dirty=true;
                versions[slot++]=v;
            }
        return dirty;
    }
    private double d,u,v,ed,eu,ev;

    void clear() { origin=null; valid=false; }
    boolean active() { return valid; }

    boolean update(ClientLevel level, BlockPos pos, Direction.Axis normal, Vec3 eye) {
        int a=normal==Direction.Axis.X ? 0 : normal==Direction.Axis.Y ? 1 : 2;
        long revision=WallOcclusion.epoch();
        boolean changed=(epoch!=revision || !pos.equals(origin) || a!=axis) && changed(pos,a);
        epoch=revision;
        if(changed) {
            boolean same=valid && pos.equals(origin) && a==axis;
            origin=pos.immutable(); axis=a;
            valid=false;
            if(!level.hasChunkAt(pos) || SableGuard.protects(level,pos)) return true;
            var state=level.getBlockState(pos);
            if(state.canOcclude() || !state.getFluidState().isEmpty()
                    || !solidSlice(OccluderShapes.volume(state,level,pos,true),a)) return true;
            d=(a==0?pos.getX():a==1?pos.getY():pos.getZ())+.5;
            u=a==0?pos.getY():a==1?pos.getZ():pos.getX();
            v=a==0?pos.getZ():a==1?pos.getX():pos.getY();
            for(int j=-4;j<=4;j++) {
                int row=0;
                for(int i=-4;i<=4;i++) {
                    var p=switch(a) {
                        case 0 -> pos.offset(0,i,j);
                        case 1 -> pos.offset(j,0,i);
                        default -> pos.offset(i,j,0);
                    };
                    if(!level.hasChunkAt(p) || SableGuard.protects(level,p)) continue;
                    var s=level.getBlockState(p);
                    if(s.getFluidState().isEmpty() && solidSlice(OccluderShapes.volume(s,level,p,true),a))
                        row|=1<<(i+4);
                }
                same &= rows[j+4]==row;
                rows[j+4]=row;
            }
            valid=true;
            // A dirty column need not change any coverage bits (e.g. a belt below the glass).
            changed=!same;
        }
        ed=(a==0?eye.x:a==1?eye.y:eye.z)-d;
        eu=(a==0?eye.y:a==1?eye.z:eye.x)-u;
        ev=(a==0?eye.z:a==1?eye.x:eye.y)-v;
        return changed;
    }

    // Bound the projection of all block centres before following visual pointers.
    // Clamping depth to the far side of the window keeps the projection finite.
    boolean intersectsSection(BlockPos p) {
        double a=(axis==0?p.getX():axis==1?p.getY():p.getZ())+.5-d;
        double b=a+15;
        return WindowSection.intersects(a,b,
                (axis==0?p.getY():axis==1?p.getZ():p.getX())+.5-u,
                (axis==0?p.getZ():axis==1?p.getX():p.getY())+.5-v,ed,eu,ev);
    }

    boolean candidate(BlockPos p) {
        double depth=(axis==0?p.getX():axis==1?p.getY():p.getZ())+.5-d;
        if (depth*ed>=0 || Math.abs(ed)<.06 || Math.abs(depth-ed)>128) return false;
        double t=ed/(ed-depth);
        double x=eu+((axis==0?p.getY():axis==1?p.getZ():p.getX())+.5-u-eu)*t;
        double y=ev+((axis==0?p.getZ():axis==1?p.getX():p.getY())+.5-v-ev)*t;
        return x>=-4 && x<5 && y>=-4 && y<5 && (rows[(int)Math.floor(y)+4] & (1<<((int)Math.floor(x)+4)))!=0;
    }

    boolean covers(AABB b) {
        if (!valid || b==null || epoch!=WallOcclusion.epoch()) return false;
        return switch(axis) {
            case 0 -> project(b.minX-d,b.minY-u,b.minZ-v,b.maxX-d,b.maxY-u,b.maxZ-v);
            case 1 -> project(b.minY-d,b.minZ-u,b.minX-v,b.maxY-d,b.maxZ-u,b.maxX-v);
            default -> project(b.minZ-d,b.minX-u,b.minY-v,b.maxZ-d,b.maxX-u,b.maxY-v);
        };
    }

    private boolean project(double d0,double u0,double v0,double d1,double u1,double v1) {
        if (!(ed<-.06 && d0>.01 || ed>.06 && d1<-.01) || d1<d0 || u1<u0 || v1<v0) return false;
        double a=ed/(ed-d0), b=ed/(ed-d1);
        return WindowMask.contains(rows,eu+Math.min((u0-eu)*a,(u0-eu)*b),
            ev+Math.min((v0-ev)*a,(v0-ev)*b),eu+Math.max((u1-eu)*a,(u1-eu)*b),
            ev+Math.max((v1-ev)*a,(v1-ev)*b));
    }
}
