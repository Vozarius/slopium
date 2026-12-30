package dev.slopium.visibility;

import dev.slopium.client.SlopiumConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Negative broad phase for the null-entity query in Particle.move only.
 * A certificate covers every swept box with the same six integer bounds.
 * Only vanilla air can pass the interior test. The shell follows the
 * large-shape / moving-piston rules in 1.21.1 BlockCollisions.
 */
public final class ParticleSpace {
    private static final int SIZE=8192;
    private static final long[] keys=new long[SIZE], stamps=new long[SIZE];
    private static final byte[] extents=new byte[SIZE];
    private static final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    private static long stamp, epoch;
    private static ClientLevel level;
    public static long queries, hits, empty, verified;
    // The isolated factory harness compares every positive proof before timing.
    public static boolean verify;
    private ParticleSpace() {}

    public static void begin() {
        var c=SlopiumConfig.get();
        var mc=Minecraft.getInstance();
        if(!mc.isSameThread()) return;
        level=null;
        if(!c.enabled || !c.cacheParticleSpace || c.disableParticles || mc.level==null ||
                mc.level.getClass()!=ClientLevel.class || !SableGuard.columnBounds()) return;
        level=mc.level;
        stamp++;
        epoch=WallOcclusion.epoch();
    }

    public static void end() {
        if(Minecraft.getInstance().isSameThread()) level=null;
    }

    public static boolean clear(Level world, AABB box, Vec3 d) {
        if(level==null || world!=level || !Minecraft.getInstance().isSameThread() || SableGuard.failed()) return false;
        long geometry=WallOcclusion.epoch();
        if(epoch!=geometry) { stamp++; epoch=geometry; }
        double x0=box.minX+Math.min(0,d.x), x1=box.maxX+Math.max(0,d.x);
        double y0=box.minY+Math.min(0,d.y), y1=box.maxY+Math.max(0,d.y);
        double z0=box.minZ+Math.min(0,d.z), z1=box.maxZ+Math.max(0,d.z);
        if(!(x0>=-30000000 && x1<=30000000 && z0>=-30000000 && z1<=30000000 && y0>=-2046 && y1<=2046)) return false;
        int x=Mth.floor(x0-1e-7),y=Mth.floor(y0-1e-7),z=Mth.floor(z0-1e-7);
        int dx=Mth.floor(x1+1e-7)-x,dy=Mth.floor(y1+1e-7)-y,dz=Mth.floor(z1+1e-7)-z;
        if(((dx|dy|dz)&~1)!=0) return false;
        int shape=dx+2*dy+4*dz;
        long key=BlockPos.asLong(x,y,z);
        int slot=(x*0x8da6b343 ^ y*0xd8163841 ^ z*0xcb1ab31f ^ shape*0x9e3779b9) & (SIZE-1);
        queries++;
        if(stamps[slot]==stamp && keys[slot]==key && (extents[slot]&7)==shape) {
            hits++;
            if(extents[slot]<0) return false;
            empty++;
            return true;
        }
        boolean free=scan(level,x,y,z,x+dx,y+dy,z+dz);
        if(geometry!=WallOcclusion.epoch()) return false;
        keys[slot]=key;
        stamps[slot]=stamp;
        extents[slot]=(byte)(free?shape:shape|128);
        if(free) empty++;
        return free;
    }

    private static boolean scan(ClientLevel world,int x,int y,int z,int X,int Y,int Z) {
        // At most four existing columns, no load or generation request.
        for(int cx=(x-1)>>4;cx<=(X+1)>>4;cx++) for(int cz=(z-1)>>4;cz<=(Z+1)>>4;cz++) {
            if(SableGuard.protects(world,pos.set(cx<<4,y,cz<<4))) return false;
            var chunk=world.getChunkForCollisions(cx,cz);
            if(chunk==null || chunk.getClass()!=LevelChunk.class) return false;
            int xMax=Math.min(X+1,(cx<<4)+15), zMax=Math.min(Z+1,(cz<<4)+15);
            for(int i=Math.max(x-1,cx<<4);i<=xMax;i++) for(int k=Math.max(z-1,cz<<4);k<=zMax;k++) {
                int sides=(i<x||i>X?1:0)+(k<z||k>Z?1:0);
                for(int j=y-1;j<=Y+1;j++) {
                    int edge=sides+(j<y||j>Y?1:0);
                    if(edge==3) continue;
                    var state=chunk.getBlockState(pos.set(i,j,k));
                    if(edge==1) {
                        if(state.hasLargeCollisionShape()) return false;
                    } else if(edge==2) {
                        if(state.is(Blocks.MOVING_PISTON)) return false;
                    } else if(!state.is(Blocks.AIR) && !state.is(Blocks.CAVE_AIR) && !state.is(Blocks.VOID_AIR)) return false;
                }
            }
        }
        return true;
    }
}
