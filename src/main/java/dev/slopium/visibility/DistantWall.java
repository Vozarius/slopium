package dev.slopium.visibility;

import dev.slopium.client.Slopium;
import dev.slopium.compat.IntegrationPolicy;
import dev.slopium.client.SlopiumConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.lang.reflect.Method;

/** Conservative near-wall proof for the distant terrain draw only. */
public final class DistantWall {
    private DistantWall() {}
    public static long skipped;
    private static long revision=-1, epoch=-1;
    private static boolean closed;

    public static boolean skip() {
        var c=SlopiumConfig.get();
        if(!c.enabled || !c.cameraCulling || !c.distantGeometry || !VisibilityPool.cameraReady()
                || !Minecraft.getInstance().isSameThread() || !Shaders.safe()) return false;
        long camera=VisibilityPool.cameraRevision(), geometry=WallOcclusion.epoch();
        if(camera!=revision || geometry!=epoch) {
            revision=camera;
            epoch=geometry;
            closed=VisibilityPool.closedViewport();
        }
        if(!closed || geometry!=WallOcclusion.epoch()) return false;
        skipped++;
        return true;
    }

    public static IntegrationPolicy.Terrain backend() {
        return net.neoforged.fml.ModList.get().getModContainerById("distanthorizons")
                .map(m -> IntegrationPolicy.terrain(m.getModInfo().getVersion().toString()))
                .orElse(IntegrationPolicy.Terrain.OFF);
    }

    public static boolean supported() { return backend() != IntegrationPolicy.Terrain.OFF; }

    public static boolean safeShaders() { return Shaders.safe(); }

    private static final class Shaders {
        private static Object iris;
        private static Method pack, shadow;
        private static boolean unsupported;
        static {
            unsupported=!supported() || Slopium.loaded("oculus") || Slopium.loaded("immersive_portals");
            if(Slopium.loaded("iris")) try {
                var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                iris=api.getMethod("getInstance").invoke(null);
                pack=api.getMethod("isShaderPackInUse");
                shadow=api.getMethod("isRenderingShadowPass");
                if(iris==null) unsupported=true;
            } catch(ReflectiveOperationException | LinkageError failure) { unsupported=true; }
        }
        static boolean safe() {
            if(unsupported) return false;
            try { return iris==null || !(boolean)pack.invoke(iris) && !(boolean)shadow.invoke(iris); }
            catch(ReflectiveOperationException | LinkageError failure) { unsupported=true; return false; }
        }
    }

    static boolean covered(Matrix4fc view, Matrix4fc projection, Vec3 eye) {
        var mc=Minecraft.getInstance();
        var level=mc.level;
        if(level==null || !eye.equals(mc.gameRenderer.getMainCamera().getPosition())
                || SableGuard.protects(level,BlockPos.containing(eye))
                || projection.m23()!=-1 || projection.m33()!=0) return false;
        var inv=new Matrix4f(projection).mul(view).invert();
        var forward=inv.transformProject(new Vector3f(0,0,.99f));
        int axis=forward.maxComponent(), sign=forward.get(axis)>0 ? 1 : -1;
        double depth=component(eye,axis);
        int start=(int)Math.floor(depth);
        for(int i=1;i<=4;i++) {
            int cell=start+sign*i;
            int u=(axis+1)%3, v=(axis+2)%3;
            var center=at(axis,cell,(int)Math.floor(component(eye,u)),(int)Math.floor(component(eye,v)));
            if(!solid(level,center)) continue;
            // Intersect just inside the front face. A corner that exits at
            // the bottom or side of a cube before its centre is still blocked.
            // Retain the centre plane for the near-camera guard.
            var rect=footprint(inv,axis,front(cell,sign)-depth);
            if(rect==null) rect=footprint(inv,axis,cell+.5-depth);
            if(rect==null) continue;
            double x=component(eye,u), y=component(eye,v);
            int minX=(int)Math.floor(x+rect[0]-.01), maxX=(int)Math.floor(x+rect[2]+.01);
            int minY=(int)Math.floor(y+rect[1]-.01), maxY=(int)Math.floor(y+rect[3]+.01);
            if(maxX-minX>10 || maxY-minY>10) continue;
            boolean ok=true;
            for(int j=minY;j<=maxY && ok;j++)
                for(int k=minX;k<=maxX;k++) if(!solid(level,at(axis,cell,k,j))) { ok=false; break; }
            if(ok) return true;
        }
        return false;
    }

    static double front(int cell,int sign) {
        return cell+(sign>0 ? .0625 : .9375);
    }

    static double[] footprint(Matrix4fc inv,int axis,double plane) {
        double left=32,bottom=32,right=-32,top=-32;
        int u=(axis+1)%3, v=(axis+2)%3;
        for(int i=0;i<4;i++) {
            int x=(i&1)*2-1, y=(i&2)-1;
            var a=inv.transformProject(new Vector3f(x,y,-1));
            var b=inv.transformProject(new Vector3f(x,y,.998f));
            double t=(plane-a.get(axis))/(b.get(axis)-a.get(axis));
            if(!(t>0 && t<1 && Math.signum(plane)*(plane-a.get(axis))>.51)) return null;
            double s=a.get(u)+t*(b.get(u)-a.get(u)), r=a.get(v)+t*(b.get(v)-a.get(v));
            if(!(Math.abs(s)<16 && Math.abs(r)<16)) return null;
            left=Math.min(left,s); right=Math.max(right,s);
            bottom=Math.min(bottom,r); top=Math.max(top,r);
        }
        return new double[]{left,bottom,right,top};
    }
    private static double component(Vec3 eye,int n) { return n==0?eye.x:n==1?eye.y:eye.z; }
    private static BlockPos at(int axis,int cell,int u,int v) {
        return axis==0 ? new BlockPos(cell,u,v) : axis==1 ? new BlockPos(v,cell,u) : new BlockPos(u,v,cell);
    }
    private static boolean solid(net.minecraft.client.multiplayer.ClientLevel world, BlockPos p) {
        if(!world.hasChunkAt(p) || SableGuard.protects(world,p)) return false;
        var state=world.getBlockState(p);
        return state.getRenderShape()==RenderShape.MODEL && !state.hasBlockEntity()
            && state.isSolidRender(world,p) && state.getFluidState().isEmpty()
            && BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft")
            && net.minecraft.world.level.block.Block.isShapeFullBlock(state.getShape(world,p));
    }
}
