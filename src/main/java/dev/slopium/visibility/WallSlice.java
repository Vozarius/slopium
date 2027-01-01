package dev.slopium.visibility;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/** A box capped by an opaque wall, optionally shortened by opaque side planes. */
final class WallSlice {
    interface Blocks { boolean solid(int axis,int depth,int u,int v); }

    static boolean covered(Matrix4fc inverse,Vec3 eye,int axis,int wall,
                           int left,int bottom,int right,int top,Blocks blocks) {
        // A ray starts somewhere in the projected near rectangle. Include all
        // possible starts when checking a ceiling, floor or side wall.
        for(int i=0;i<4;i++) {
            var a=inverse.transformProject(new Vector3f((i&1)*2-1,(i&2)-1,-1));
            if(!a.isFinite() || a.lengthSquared()>.25f) return false;
        }
        double d=axis==0?eye.x:axis==1?eye.y:eye.z;
        double u=axis==0?eye.y:axis==1?eye.z:eye.x;
        double v=axis==0?eye.z:axis==1?eye.x:eye.y;
        int from=Math.min(wall,(int)Math.floor(d-.51)),to=Math.max(wall,(int)Math.floor(d+.51));
        int loU=Math.min(left,(int)Math.floor(u-.51)),hiU=Math.max(right,(int)Math.floor(u+.51));
        int loV=Math.min(bottom,(int)Math.floor(v-.51)),hiV=Math.max(top,(int)Math.floor(v+.51));
        if((long)(hiU-loU+1)*(hiV-loV+1)*(to-from+1)>4608)return false;

        // Only trim the part beyond a complete slab. At shared edges both
        // planes must be solid. A hole in any required slab keeps DH enabled.
        for(int sign=-1;sign<=1;sign+=2) {
            int edge=sign<0?left:right;
            for(int x=(int)Math.floor(u)+sign;sign*(edge-x)>0;x+=sign) {
                if(sign*(x+.5-u)<=1.01 || !slab(axis,from,to,x,loV,hiV,false,blocks)) continue;
                if(sign<0) left=x; else right=x;
                break;
            }
        }
        for(int sign=-1;sign<=1;sign+=2) {
            int edge=sign<0?bottom:top;
            for(int y=(int)Math.floor(v)+sign;sign*(edge-y)>0;y+=sign) {
                if(sign*(y+.5-v)<=1.01 || !slab(axis,from,to,y,loU,hiU,true,blocks)) continue;
                if(sign<0) bottom=y; else top=y;
                break;
            }
        }
        for(int y=bottom;y<=top;y++) for(int x=left;x<=right;x++)
            if(!blocks.solid(axis,wall,x,y)) return false;
        return true;
    }

    private static boolean slab(int axis,int from,int to,int fixed,int lo,int hi,boolean swap,Blocks blocks) {
        for(int d=from;d<=to;d++) for(int i=lo;i<=hi;i++)
            if(!blocks.solid(axis,d,swap?i:fixed,swap?fixed:i)) return false;
        return true;
    }
}
