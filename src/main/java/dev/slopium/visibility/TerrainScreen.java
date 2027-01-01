package dev.slopium.visibility;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

/** Angular cells on a plane facing the dominant horizontal camera direction.
 * A bit requires every ray in the cell to cross a solid rectangle at one depth.
 * Adjacent bits may use entirely different walls. */
final class TerrainScreen {
    private static Vec3 lastEye;
    private static TerrainScreen last;
    private static long epoch, generation, moved;
    private static final long[] versions=new long[9];
    private final long[] rows=new long[64];
    private final int axis,sign;
    TerrainScreen(int axis,int sign) {this.axis=axis;this.sign=sign;}

    static TerrainScreen current() {
        var mc=Minecraft.getInstance();
        if(!VisibilityPool.cameraReady() || mc.level==null || !mc.isSameThread()) return null;
        var camera=mc.gameRenderer.getMainCamera();
        var eye=camera.getPosition();
        var look=camera.getLookVector();
        int axis=Math.abs(look.x)>Math.abs(look.z)?0:2;
        int sign=look.get(axis)>0?1:-1;
        long frame=dev.slopium.client.Slopium.frame();
        if(!eye.equals(lastEye)) {
            lastEye=eye;
            moved=frame;
            last=null;
        }
        if(frame-moved<3 || SableGuard.protects(mc.level,BlockPos.containing(eye))) return null;
        long revision=WallOcclusion.epoch();
        boolean dirty=last==null || last.axis!=axis || last.sign!=sign;
        if(dirty || revision!=epoch) {
            epoch=revision;
            long gen=VisibilityGeometry.generation();
            dirty|=gen!=generation;
            generation=gen;
            int k=0;
            for(int i=-1;i<=1;i++) for(int j=-1;j<=1;j++) {
                long v=VisibilityGeometry.version(ChunkPos.asLong(((int)Math.floor(eye.x)>>4)+i,((int)Math.floor(eye.z)>>4)+j));
                dirty|=versions[k]!=v;
                versions[k++]=v;
            }
        }
        if(dirty) {
            var next=new TerrainScreen(axis,sign);
            next.build(mc.level,eye);
            if(last==null || last.axis!=axis || last.sign!=sign || !Arrays.equals(last.rows,next.rows)) last=next;
        }
        if(epoch==WallOcclusion.epoch()) {
            for(long row:last.rows) if(row!=0) return last;
        }
        return null;
    }

    private void build(ClientLevel world,Vec3 eye) {
        double d=axis==0?eye.x:eye.z;
        double u=axis==0?eye.z:eye.x;
        double v=eye.y;
        int base=(int)Math.floor(u)-16, bottom=(int)Math.floor(v)-16;
        var cursor=new BlockPos.MutableBlockPos();
        int[] plane=new int[32];
        for(int i=1;i<=15;i++) {
            int depth=(int)Math.floor(d)+sign*i;
            double distance=sign*(depth+.5-d);
            if(distance<.85) continue;
            int r=Math.min(16,(int)Math.ceil(2*distance)+2);
            Arrays.fill(plane,0);
            for(int y=16-r;y<16+r;y++) for(int x=16-r;x<16+r;x++) {
                if(DistantWall.solid(world,axis==0?cursor.set(depth,bottom+y,base+x):cursor.set(base+x,bottom+y,depth)))
                    plane[y]|=1<<x;
            }
            fill(plane,u-base,v-bottom,distance);
        }
    }

    void fill(int[] plane,double u,double v,double depth) {
        // Leave extra space for subpixel jitter and camera precision.
        double step=depth/16;
        for(int y=0;y<64;y++) {
            if(rows[y]==-1L) continue;
            int lo=(int)Math.floor(v+(y-32)*step-.08),hi=(int)Math.floor(v+(y-31)*step+.08);
            if(lo<0 || hi>31) continue;
            int full=plane[lo];
            for(int k=lo+1;k<=hi;k++) full&=plane[k];
            if(full==0) continue;
            for(int x=0;x<64;x++) {
                int a=(int)Math.floor(u+(x-32)*step-.08),b=(int)Math.floor(u+(x-31)*step+.08);
                if(a<0 || b>31) continue;
                int mask=(-1<<a)&(-1>>>(31-b));
                if((full&mask)==mask) rows[y]|=1L<<x;
            }
        }
    }

    boolean hidden(float x,float y,float z,float X,float Y,float Z) {
        float near=axis==0?(sign>0?x:-X):(sign>0?z:-Z);
        if(near<=20) return false;
        float far=axis==0?(sign>0?X:-x):(sign>0?Z:-z);
        float lo=axis==0?z:x,hi=axis==0?Z:X;
        int left=(int)Math.floor(32+16*lo/(lo<0?near:far)-.02);
        int right=(int)Math.floor(32+16*hi/(hi>0?near:far)+.02);
        int bottom=(int)Math.floor(32+16*y/(y<0?near:far)-.02);
        int top=(int)Math.floor(32+16*Y/(Y>0?near:far)+.02);
        if(left<0 || right>63 || bottom<0 || top>63) return false;
        long mask=(-1L<<left)&(-1L>>>(63-right));
        for(int k=bottom;k<=top;k++) if((rows[k]&mask)!=mask) return false;
        return true;
    }
}
