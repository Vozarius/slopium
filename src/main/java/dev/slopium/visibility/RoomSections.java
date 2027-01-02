package dev.slopium.visibility;

import dev.slopium.client.Slopium;
import dev.slopium.client.SlopiumConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/** Local CPU proof for a sealed view. No readback of Sodium's depth or section buffers.
 * A visible ray must cross a connected sequence of cells from the near plane.
 * We keep even paths that turn corners. Any escape to the boundary fails open. */
public final class RoomSections {
    private static final RoomSections CACHE=new RoomSections();
    private final int[] queue=new int[32*32*32], visited=new int[32*32*32];
    private final long[] versions=new long[9];
    private int stamp;
    private long revision=-1,epoch=-1,generation=-1,changed;
    private Mask opaque,glass;
    private boolean triedGlass;
    private final FrustumIntersection planes=new FrustumIntersection();
    private final BlockPos.MutableBlockPos cursor=new BlockPos.MutableBlockPos();
    public static long builds,closed,glassClosed,hidden,buildNs;
    static final class Mask {
        final int sx,sy,sz;
        long cells;
        int minX=Integer.MAX_VALUE,minY=minX,minZ=minX,maxX=Integer.MIN_VALUE,maxY=maxX,maxZ=maxX;
        Mask(int x,int y,int z){sx=x>>4;sy=y>>4;sz=z>>4;}
        void visit(int x,int y,int z){
            cells|=1L<<(((x>>4)-sx)+3*((y>>4)-sy)+9*((z>>4)-sz));
            minX=Math.min(minX,x);maxX=Math.max(maxX,x);
            minY=Math.min(minY,y);maxY=Math.max(maxY,y);
            minZ=Math.min(minZ,z);maxZ=Math.max(maxZ,z);
        }
        boolean excludes(AABB b){
            if(b==null || !Double.isFinite(b.minX+b.maxX+b.minY+b.maxY+b.minZ+b.maxZ))return false;
            if(b.maxX<minX-.25 || b.minX>maxX+1.25 || b.maxY<minY-.25 || b.minY>maxY+1.25
                    || b.maxZ<minZ-.25 || b.minZ>maxZ+1.25)return true;
            int x0=(int)Math.floor((b.minX-.25)/16)-sx,x1=(int)Math.floor((b.maxX+.25)/16)-sx;
            int y0=(int)Math.floor((b.minY-.25)/16)-sy,y1=(int)Math.floor((b.maxY+.25)/16)-sy;
            int z0=(int)Math.floor((b.minZ-.25)/16)-sz,z1=(int)Math.floor((b.maxZ+.25)/16)-sz;
            if(x0<0||y0<0||z0<0||x1>2||y1>2||z1>2)return false;
            for(int z=z0;z<=z1;z++)for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++)
                if((cells&(1L<<(x+3*y+9*z)))!=0)return false;
            return true;
        }
    }

    interface Cell {int at(int x,int y,int z);}
    // 0 outside, 1 open, 2 solid. All cells touching the near plane are seeds.
    Mask flood(int ox,int oy,int oz,Cell cell){
        if(++stamp==0){java.util.Arrays.fill(visited,0);stamp=1;}
        int head=0,end=0;
        for(int z=15;z<=17;z++)for(int y=15;y<=17;y++)for(int x=15;x<=17;x++){
            int id=x+(y<<5)+(z<<10);
            visited[id]=stamp;
            queue[end++]=id;
        }
        var result=new Mask(ox,oy,oz);
        while(head<end){
            if(head>=4096)return null;
            int id=queue[head++],x=id&31,y=id>>5&31,z=id>>10;
            int type=cell.at(ox+x,oy+y,oz+z);
            if(type==0)continue;
            result.visit(ox+x,oy+y,oz+z);
            if(type==2)continue;
            if(x==0||x==31||y==0||y==31||z==0||z==31)return null;
            for(int d=1;d<=1024;d*=32){
                if(visited[id-d]!=stamp){visited[id-d]=stamp;queue[end++]=id-d;}
                if(visited[id+d]!=stamp){visited[id+d]=stamp;queue[end++]=id+d;}
            }
        }
        return result.cells==0?null:result;
    }

    static Mask current(boolean glass){
        if(!SlopiumConfig.get().enabled || !SlopiumConfig.get().cameraCulling || !SlopiumConfig.get().roomSections || !VisibilityPool.cameraReady() || !Minecraft.getInstance().isSameThread())return null;
        return VisibilityPool.room(CACHE,glass);
    }

    Mask query(Matrix4fc view,Matrix4fc projection,Vec3 eye,boolean allowGlass){
        var mc=Minecraft.getInstance();
        if(mc.level==null || !eye.equals(mc.gameRenderer.getMainCamera().getPosition())
                || projection.m23()!=-1 || projection.m33()!=0 || !dev.slopium.compat.ShaderGuard.safe())return null;
        long now=Slopium.frame(),camera=VisibilityPool.cameraRevision(),edits=WallOcclusion.epoch();
        boolean moved=camera!=revision;
        int cx=(int)Math.floor(eye.x),cy=(int)Math.floor(eye.y),cz=(int)Math.floor(eye.z);
        if(moved || edits!=epoch){
            long gen=VisibilityGeometry.generation();
            boolean dirty=moved || generation!=gen;
            generation=gen;
            int i=0;
            for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
                long v=VisibilityGeometry.version(ChunkPos.asLong((cx>>4)+x,(cz>>4)+z));
                dirty|=versions[i]!=v;versions[i++]=v;
            }
            if(dirty){
                opaque=glass=null;triedGlass=valid=tested=false;
                changed=now;
            }
            revision=camera;epoch=edits;
        }
        if(now-changed<2 || SableGuard.failed())return null;
        if(!tested){
            tested=true;
            if(SableGuard.protects(mc.level,cursor.set(cx,cy,cz)) || !mc.level.getBlockState(cursor).isAir())return null;
            var matrix=new Matrix4f(projection).mul(view);
            var inverse=new Matrix4f(matrix).invert();
            if(!inverse.isFinite())return null;
            for(int i=0;i<4;i++){
                var near=inverse.transformProject(new Vector3f((i&1)*2-1,(i&2)-1,-1));
                if(!near.isFinite() || near.lengthSquared()>.25f)return null;
            }
            planes.set(matrix);
            // The camera may be closer than half a block. Require the projected
            // near rectangle to be entirely in front of one full cube's face.
            var dir=inverse.transformProject(new Vector3f(0,0,.99f));
            int axis=dir.maxComponent();
            int sign=dir.get(axis)>0?1:-1;
            double offset=component(eye,axis);
            double distance=Math.floor(offset)+(sign>0?1:0)+sign*.012-offset;
            if(Math.abs(distance)<.60){
                double[] rect=DistantWall.footprint(inverse,axis,distance,.08);
                int u=(axis+1)%3,v=(axis+2)%3;
                if(rect!=null && inside(component(eye,u),rect[0],rect[2]) && inside(component(eye,v),rect[1],rect[3])){
                    cursor.set(cx+(axis==0?sign:0),cy+(axis==1?sign:0),cz+(axis==2?sign:0));
                    boolean solid=DistantWall.solid(mc.level,cursor);
                    if(solid || transparent(mc.level,cursor)){
                        Mask near=new Mask(cx-16,cy-16,cz-16);
                        near.visit(cx,cy,cz);
                        near.visit(cursor.getX(),cursor.getY(),cursor.getZ());
                        if(solid){opaque=near;closed++;}
                        else {glass=near;glassClosed++;}
                        builds++;
                        triedGlass=valid=true;
                        return edits==WallOcclusion.epoch() && (solid || allowGlass)?near:null;
                    }
                }
            }
            opaque=build(eye,cx,cy,cz,false);
            if(opaque!=null)closed++;
            triedGlass=opaque!=null;
            valid=true;
        }
        if(!valid || edits!=WallOcclusion.epoch())return null;
        if(opaque!=null || !allowGlass)return opaque;
        if(!triedGlass){
            triedGlass=true;glass=build(eye,cx,cy,cz,true);
            if(glass!=null)glassClosed++;
        }
        return edits==WallOcclusion.epoch()?glass:null;
    }
    private static double component(Vec3 p,int i){return i==0?p.x:i==1?p.y:p.z;}
    static boolean inside(double center,double lo,double hi){
        return center+lo>Math.floor(center)+.025 && center+hi<Math.floor(center)+.975;
    }
    private static boolean transparent(net.minecraft.client.multiplayer.ClientLevel world,BlockPos p){
        if(!world.hasChunkAt(p) || SableGuard.protects(world,p))return false;
        var state=world.getBlockState(p);
        if(state.isAir() || state.canOcclude() || !state.getFluidState().isEmpty())return false;
        var block=state.getBlock();
        var id=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
        return (block instanceof net.minecraft.world.level.block.TransparentBlock ||
                id.getNamespace().equals("create") && id.getPath().endsWith("_window"))
                && net.minecraft.world.level.block.Block.isShapeFullBlock(state.getShape(world,p));
    }
    private boolean valid,tested;
    static boolean excludes(net.minecraft.world.level.block.entity.BlockEntity be,boolean glass){
        var mask=current(glass);
        if(mask==null || !mask.excludes(CreateWallControl.bounds(be)))return false;
        hidden++;
        return true;
    }
    private Mask build(Vec3 eye,int x,int y,int z,boolean allowGlass){
        long start=System.nanoTime();builds++;
        var world=Minecraft.getInstance().level;
        Mask mask=flood(x-16,y-16,z-16,(a,b,c)->{
            float dx=(float)(a-eye.x),dy=(float)(b-eye.y),dz=(float)(c-eye.z);
            if(!planes.testAab(dx-.08f,dy-.08f,dz-.08f,dx+1.08f,dy+1.08f,dz+1.08f))return 0;
            cursor.set(a,b,c);
            if(DistantWall.solid(world,cursor))return 2;
            if(allowGlass && transparent(world,cursor))return 2;
            return 1;
        });
        buildNs+=System.nanoTime()-start;
        return mask;
    }
}
