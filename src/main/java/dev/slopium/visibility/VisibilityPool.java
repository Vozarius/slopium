package dev.slopium.visibility;

import dev.slopium.client.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Render-thread snapshot. Readers enqueue work; only the frame processor traces geometry. */
public final class VisibilityPool {
    private record Key(int x, int y, int z, boolean mechanism) {}
    private static final class Entry {
        Entry next;
        CameraCells.Cell cell;
        final Key key;
        Vec3 point;
        Vec3 eye, samplePoint;
        BlockPos witness, anyWitness;
        ModelProof opaqueProof, anyProof;
        long geometryGeneration, traced;
        long[] columns, versions;
        int pathCount;
        boolean pathValid;
        long sampled=-1, epoch=-1, requested;
        int result, knownMask, wanted;
        int distanceLimit=128;
        boolean known, queued, live=true;
        long cameraFrame=Long.MIN_VALUE;
        net.minecraft.world.phys.AABB bounds;
        boolean outside;
        Entry(Key key, Vec3 point) { this.key=key; this.point=point; }
    }
    /** BE-owned direct reference into the same pool used by particles and other readers. */
    public static final class Handle {
        final Vec3 point;
        private Entry entry;
        private long generation=-1;
        public long boundsFrame=Long.MIN_VALUE;
        public net.minecraft.world.phys.AABB bounds, rawBounds;
        public Handle(Vec3 point){this.point=point;}
    }
    private static final CameraCells CELLS = new CameraCells();
    private static long generation;
    private static Entry entry(Handle handle){
        if(handle.generation!=generation || handle.entry==null || !handle.entry.live){
            handle.entry=entry(handle.point,true);handle.generation=generation;
        }
        if(handle.entry!=null)handle.entry.requested=Slopium.frame();
        return handle.entry;
    }
    // Max 16K entries per kind. Hash all coordinates independently: the old
    // record hash aliases adjacent strips of the same plane every 31 cells.
    // Probe without materializing a key for every particle on every frame.
    private static final Entry[] TABLE=new Entry[65536];
    private static int slot(int x,int y,int z,boolean mechanism) {
        int h=x*0x8da6b343 ^ y*0xd8163841 ^ z*0xcb1ab31f;
        return (h ^ (h>>>16) ^ (mechanism?0x8000:0)) & 65535;
    }
    private static Entry find(int at,int x,int y,int z,boolean mechanism) {
        for(Entry e=TABLE[at];e!=null;e=e.next) {
            var k=e.key;
            if(k.x==x && k.y==y && k.z==z && k.mechanism==mechanism) return e;
        }
        return null;
    }
    public static int size() { return createEntries+particleEntries; }
    private static final ArrayDeque<Entry> CREATE=new ArrayDeque<>(), PARTICLES=new ArrayDeque<>(), SWEEP=new ArrayDeque<>();
    private static ClientLevel world;
    private static net.minecraft.client.renderer.culling.Frustum cameraFrustum;
    private static final org.joml.Matrix4f viewMatrix=new org.joml.Matrix4f(),projectionMatrix=new org.joml.Matrix4f();
    private static Vec3 viewEye;
    private static long cameraFrame=Long.MIN_VALUE, cameraRevision;
    private static long processed=Long.MIN_VALUE;
    private static boolean particleTurn;
    private static int steps, createEntries, particleEntries;
    private static long deadline;
    private VisibilityPool() {}

    private static void world(ClientLevel level) {
        if(world==level) return;
        generation++; CELLS.clear(); Arrays.fill(TABLE,null); CREATE.clear(); PARTICLES.clear(); SWEEP.clear();
        VisibilityGeometry.reset();
        SectionVisibility.clear();
        cameraFrustum=null;cameraFrame=Long.MIN_VALUE;
        viewEye=null;
        world=level; processed=Long.MIN_VALUE; createEntries=particleEntries=0;
    }
    public static void clear() { world(null); }
    private static void discard(Entry e) {
        if(!e.live) return;
        var k=e.key;
        int at=slot(k.x,k.y,k.z,k.mechanism);
        Entry prev=null;
        for(Entry item=TABLE[at];item!=null;item=item.next) {
            if(item==e) {
                if(prev==null) TABLE[at]=e.next;
                else prev.next=e.next;
                e.next=null;
                e.live=false;
                if(e.cell!=null) CELLS.leave(e.cell);
                if(k.mechanism) createEntries--; else particleEntries--;
                return;
            }
            prev=item;
        }
    }
    private static boolean finite(Vec3 p) { return Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z); }
    private static void enqueue(Entry e) {
        if(e.queued) return;
        e.queued=true; (e.key.mechanism?CREATE:PARTICLES).addLast(e);
    }
    public static void captureCamera(org.joml.Matrix4fc view,org.joml.Matrix4fc projection,Vec3 eye) {
        world(Minecraft.getInstance().level);
        cameraFrame=Slopium.frame();
        var c=SlopiumConfig.get();
        if(!c.enabled||!c.cameraCulling){cameraFrustum=null;return;}
        if(cameraFrustum!=null&&view.equals(viewMatrix)&&projection.equals(projectionMatrix)&&eye.equals(viewEye))return;
        cameraRevision++;
        viewMatrix.set(view);projectionMatrix.set(projection);viewEye=eye;
        var frustum=new net.minecraft.client.renderer.culling.Frustum(viewMatrix,projectionMatrix);
        frustum.prepare(eye.x,eye.y,eye.z);
        if(c.cameraCulling)cameraFrustum=frustum;
    }
    static RoomSections.Mask room(RoomSections rooms,boolean glass) {
        return rooms.query(viewMatrix,projectionMatrix,viewEye,glass);
    }
    static boolean closedViewport() {
        return DistantWall.covered(viewMatrix,projectionMatrix,viewEye);
    }
    public static boolean cameraReady(){return cameraFrustum!=null&&cameraFrame==Slopium.frame()&&world==Minecraft.getInstance().level;}
    /** Camera and wall results occupy the same entry, but have independent lifetimes. */
    public static boolean outsideCamera(Vec3 point,boolean mechanism,net.minecraft.world.phys.AABB bounds) {
        var mc=Minecraft.getInstance();var c=SlopiumConfig.get();
        if(!c.enabled||!c.cameraCulling||!mc.isSameThread()||mc.level==null||bounds==null||!finite(point)
            ||cameraFrustum==null||cameraFrame!=Slopium.frame()||world!=mc.level
            ||!Double.isFinite(bounds.minX+bounds.minY+bounds.minZ+bounds.maxX+bounds.maxY+bounds.maxZ)) return false;
        if(SableGuard.protects(mc.level,BlockPos.containing(point))) return false;
        return outsideCamera(entry(point,mechanism),bounds,c);
    }
    public static boolean outsideCamera(Handle handle,net.minecraft.world.phys.AABB bounds){
        var mc=Minecraft.getInstance();var c=SlopiumConfig.get();
        if(!c.enabled||!c.cameraCulling||!mc.isSameThread()||mc.level==null||world!=mc.level
            ||bounds==null||cameraFrustum==null||cameraFrame!=Slopium.frame())return false;
        if(!Double.isFinite(bounds.minX+bounds.minY+bounds.minZ+bounds.maxX+bounds.maxY+bounds.maxZ))return false;
        return outsideCamera(entry(handle),bounds,c);
    }
    private static boolean outsideCamera(Entry e,net.minecraft.world.phys.AABB bounds,SlopiumConfig c){
        if(e==null)return false;
        if(e.cameraFrame!=cameraRevision||!bounds.equals(e.bounds)) {
            boolean groupOutside = false;
            if (c.spatialCulling && e.key.mechanism) {
                // Pool keys are eighths of blocks. Arithmetic shift floors negative coordinates.
                if (e.cell == null) e.cell = CELLS.join(e.key.x >> 3, e.key.y >> 3, e.key.z >> 3);
                groupOutside = e.cell.excludes(bounds, cameraFrustum, cameraRevision, c.diagnostics);
            }
            e.outside=groupOutside || !cameraFrustum.isVisible(bounds);
            e.bounds=bounds;e.cameraFrame=cameraRevision;
            if(c.diagnostics && !groupOutside) SlopiumStats.cameraChecks++;
        }
        if(e.outside&&c.diagnostics) SlopiumStats.cameraRejects++;
        return e.outside;
    }
    private static Entry entry(Vec3 point,boolean mechanism) {
        int x=(int)Math.floor(point.x*8),y=(int)Math.floor(point.y*8),z=(int)Math.floor(point.z*8);
        int at=slot(x,y,z,mechanism);
        Entry e=find(at,x,y,z,mechanism);
        if(e==null) {
            if((mechanism?createEntries:particleEntries)>=16384) return null;
            e=new Entry(new Key(x,y,z,mechanism),point);
            e.next=TABLE[at]; TABLE[at]=e;
            SWEEP.addLast(e);
            if(mechanism) createEntries++;else particleEntries++;
        }
        e.point=point;e.requested=Slopium.frame();return e;
    }
    /** null means not sampled yet. Budget pressure never replaces a known answer with unknown. */
    public static Boolean read(Vec3 point,Vec3 eye,boolean mechanism,boolean any) {
        return request(point,eye,mechanism,any,128);
    }
    private static Boolean request(Vec3 point,Vec3 eye,boolean mechanism,boolean any,int distanceLimit) {
        var mc=Minecraft.getInstance();
        if(!mc.isSameThread()||mc.level==null||!finite(point)||!finite(eye)) return false;
        world(mc.level);
        if(point.distanceToSqr(eye)<.0001||point.distanceToSqr(eye)>(double)distanceLimit*distanceLimit) return false;
        long now=Slopium.frame();
        Entry e=entry(point,mechanism);
        if(e==null) return false;
        return request(e,point,eye,mechanism,any,distanceLimit,now);
    }
    public static Boolean read(Handle handle,Vec3 eye,boolean any){
        var mc=Minecraft.getInstance();
        if(!mc.isSameThread()||mc.level==null||!finite(eye))return false;
        world(mc.level);
        double distance=handle.point.distanceToSqr(eye);
        if(distance<.0001||distance>128.0*128)return false;
        var e=entry(handle);if(e==null)return false;
        return request(e,handle.point,eye,true,any,128,Slopium.frame());
    }
    private static Boolean request(Entry e,Vec3 point,Vec3 eye,boolean mechanism,boolean any,int distanceLimit,long now){
        e.distanceLimit=Math.max(e.distanceLimit,distanceLimit);
        int mode=any?2:1; e.wanted|=mode;
        boolean stale=(e.knownMask&mode)==0||e.epoch!=WallOcclusion.epoch()||!eye.equals(e.eye)
            ||(!mechanism&&!point.equals(e.samplePoint))||now-e.sampled>=20;
        if(stale) enqueue(e);
        if(SlopiumConfig.get().diagnostics) {
            SlopiumStats.visibilityReads++;
            if((e.knownMask&mode)!=0) SlopiumStats.visibilityHits++;
            else SlopiumStats.visibilityUnknown++;
        }
        // Retain the previous answer while a fresh check is queued. No camera/TTL flicker.
        return (e.knownMask&mode)!=0 ? (e.result & mode)!=0 : null;
    }
    public static long cameraRevision(){return cameraRevision;}
    public static boolean hiddenCracks(BlockPos pos, Vec3 eye) {
        if (pos.distToCenterSqr(eye) < 64) return false;
        Vec3 center = Vec3.atCenterOf(pos);
        if (!Boolean.TRUE.equals(read(center,eye,true,false))) return false;
        return provesHidden(entry(center,true),eye,false,new net.minecraft.world.phys.AABB(pos).inflate(.25));
    }
    // Keep moving loads in a stable one-block cell. Prove coverage of the entire
    // cell plus the item's envelope, never just the controller or the item centre.
    public static boolean hiddenLoad(Vec3 position, Vec3 eye, boolean any) {
        if (!finite(position) || position.distanceToSqr(eye) < 64) return false;
        var cell = new Vec3(Math.floor(position.x)+.5, Math.floor(position.y+.5), Math.floor(position.z)+.5);
        if (!Boolean.TRUE.equals(read(cell,eye,true,any))) return false;
        return provesHidden(entry(cell,true),eye,any,new net.minecraft.world.phys.AABB(cell,cell).inflate(1.5));
    }
    /** A valid current blocker is sufficient for a model. Do not feed another ray
     * into the shared queue merely because some unrelated chunk has changed.
     * Other modes/readers keep their normal requests and freshness checks. */
    static Boolean model(Handle handle,Vec3 eye,boolean any,net.minecraft.world.level.block.entity.BlockEntity block) {
        if (world!=null && world==block.getLevel() && finite(eye)) {
            double distance=handle.point.distanceToSqr(eye);
            if(distance<.0001 || distance>128*128) return false;
            Entry e=entry(handle);
            int mode=any?2:1;
            if(e!=null && (e.knownMask & e.result & mode)!=0) {
                var bounds=CreateWallControl.bounds(block);
                if(bounds!=null && provesHidden(e,eye,any,bounds)) {
                    if(SlopiumConfig.get().diagnostics) {
                        SlopiumStats.visibilityReads++;
                        SlopiumStats.visibilityHits++;
                        SlopiumStats.createOcclusionChecks++;
                        SlopiumStats.createOcclusionCacheHits++;
                    }
                    return true;
                }
            }
        }
        // A centre hit alone never proves that the whole model is hidden.
        return CreateOcclusion.decision(handle,eye,any)==null ? null : Boolean.FALSE;
    }

    // Called immediately after a positive model proof, on the render thread.
    static BlockPos witness(Handle handle, boolean any) {
        Entry e=handle.entry;
        if(e==null || !e.live || handle.generation!=generation) return null;
        return any ? e.anyWitness : e.witness;
    }

    /** Re-prove a hidden MODEL against its remembered blocker, never against an old centre-ray result.
     * Unknown/partial bounds stay visible. A nearer glass pane must survive an opaque query. */
    public static boolean provesHidden(Handle handle,Vec3 eye,boolean any,net.minecraft.world.phys.AABB bounds){
        var mc=Minecraft.getInstance();
        if(!mc.isSameThread()||mc.level==null||world!=mc.level||bounds==null||!finite(eye))return false;
        return provesHidden(entry(handle),eye,any,bounds);
    }
    private static boolean provesHidden(Entry e,Vec3 eye,boolean any,net.minecraft.world.phys.AABB bounds) {
        int mode=any?2:1;
        if(e==null||(e.knownMask&mode)==0||(e.result&mode)==0)return false;
        BlockPos blocker=any?e.anyWitness:e.witness;
        if(blocker==null||!world.hasChunkAt(blocker))return false;
        ModelProof proof=any?e.anyProof:e.opaqueProof;
        if(proof==null) {
            proof=new ModelProof();
            if(any)e.anyProof=proof;else e.opaqueProof=proof;
        }
        return proof.covers(world,blocker,eye,bounds,any);
    }
    /** Called once at LevelRenderer entry, after the camera has been positioned. */
    public static void process(Vec3 eye) {
        var mc=Minecraft.getInstance();
        if(!mc.isSameThread()) return;
        world(mc.level);
        if(world==null||!finite(eye)||processed==Slopium.frame()) return;
        processed=Slopium.frame();
        if(size()==0) return;
        long start=System.nanoTime();long totalDeadline=start+750_000;deadline=totalDeadline;steps=32768;
        // Snapshot queue lengths: requests are never processed twice in the same frame.
        int count=Math.min(512,CREATE.size()+PARTICLES.size());
        try {
            for(int i=0;i<count && steps>=256 && System.nanoTime()<deadline;i++) {
                particleTurn=!particleTurn;
                var queue=particleTurn?PARTICLES:CREATE;
                if(queue.isEmpty()) queue=particleTurn?CREATE:PARTICLES;
                Entry e=queue.pollFirst();
                if(e==null) break;
                e.queued=false;
                if(processed-e.requested>120) { discard(e); continue; }
                Integer answer=trace(e,eye);
                if(answer==null) { enqueue(e); continue; }
                e.result=answer&3; e.knownMask=answer>>2; e.known=true; e.sampled=processed;
                e.eye=eye; e.samplePoint=e.point; e.epoch=WallOcclusion.epoch();
            }
            // Incremental reclamation: no periodic full scan or wholesale cache eviction.
            int sweepCount=Math.min(64,SWEEP.size());
            for(int i=0;i<sweepCount && System.nanoTime()<deadline;i++) {
                Entry e=SWEEP.removeFirst();
                if(!e.queued && processed-e.requested>120) discard(e);
                else if(e.live) SWEEP.addLast(e);
            }
        } finally {
            if(SlopiumConfig.get().diagnostics) {
                long cost=System.nanoTime()-start;
                SlopiumStats.visibilityPasses++; SlopiumStats.visibilityNanos+=cost;
                SlopiumStats.visibilityMaxNanos=Math.max(SlopiumStats.visibilityMaxNanos,cost);
                SlopiumStats.visibilityEntries=size();
                SlopiumStats.visibilityPending=CREATE.size()+PARTICLES.size();
            }
        }
    }
    private static boolean unchanged(Entry e,Vec3 eye,long generation) {
        // An unchanged clear mechanism ray can only keep geometry visible.
        // Never extend a positive obstruction or a particle's lifetime this way.
        long lifetime=e.key.mechanism && (e.result&e.wanted)==0 ? 120 : 20;
        if(!e.pathValid||generation!=e.geometryGeneration||(e.knownMask&e.wanted)!=e.wanted
            ||processed-e.traced>=lifetime||!eye.equals(e.eye)||!e.point.equals(e.samplePoint)) return false;
        for(int i=0;i<e.pathCount;i++) if(VisibilityGeometry.version(e.columns[i])!=e.versions[i]) return false;
        return true;
    }
    private static Integer trace(Entry e,Vec3 eye) {
        Vec3 point=e.point;
        BlockPos target=BlockPos.containing(point);
        if(point.distanceToSqr(eye)>(double)e.distanceLimit*e.distanceLimit||SableGuard.protects(world,target)
                ||SableGuard.protects(world,BlockPos.containing(eye))) return 12;
        long generation=VisibilityGeometry.generation();
        if(unchanged(e,eye,generation)) {
            if(SlopiumConfig.get().diagnostics) SlopiumStats.visibilityPathReuse++;
            return e.result|(e.knownMask<<2);
        }
        // A fresh intersection with one remembered blocker proves occlusion even after camera movement.
        // Full-cube broad phase is necessary: isSolidRender alone assumes the ray visits this cell.
        // A nearer transparent cell can turn solid or leave the ray as the camera moves.
        // Validate that first cell before reusing a more distant opaque result.
        BlockPos reuse=e.anyWitness;
        if(reuse!=null && reuse.distToCenterSqr(eye)>=16 && (!e.key.mechanism||!reuse.equals(target)) && world.hasChunkAt(reuse)
            && net.minecraft.world.phys.shapes.Shapes.block().clip(eye,point,reuse)!=null) {
            if(SlopiumConfig.get().diagnostics) SlopiumStats.visibilityCells++;
            int mask=OccluderShapes.mask(world.getBlockState(reuse),world,reuse,eye,point);
            if((mask&1)!=0 || (e.wanted==2 && (mask&2)!=0)) {
                e.pathValid=false; // This proves hiding, not visibility of the rest of the path.
                if(SlopiumConfig.get().diagnostics) SlopiumStats.visibilityWitnessReuse++;
                if ((mask&1)!=0) {
                    e.witness=reuse;
                    return 15;
                }
                return 10;
            }
        }
        e.pathValid=false; e.pathCount=0; e.witness=null; e.anyWitness=null;
        if(e.columns==null) { e.columns=new long[16]; e.versions=new long[16]; }
        if(SlopiumConfig.get().diagnostics) {
            SlopiumStats.visibilityRays++;
            if(e.key.mechanism) SlopiumStats.createOcclusionRays++;
        }
        int[] found={0};
        Integer result=BlockGetter.traverseBlocks(eye,point,e,(entry,pos)->{
            if(--steps<0) return -1;
            long column=net.minecraft.world.level.ChunkPos.asLong(pos.getX()>>4,pos.getZ()>>4);
            if(entry.pathCount==0 || entry.columns[entry.pathCount-1]!=column) {
                if(entry.pathCount>=128) return -1;
                if(entry.pathCount==entry.columns.length){entry.columns=Arrays.copyOf(entry.columns,entry.columns.length*2);entry.versions=Arrays.copyOf(entry.versions,entry.versions.length*2);}
                entry.columns[entry.pathCount]=column;
                entry.versions[entry.pathCount++]=VisibilityGeometry.version(column);
            }
            if(!world.hasChunkAt(pos)) return 12;
            if(entry.key.mechanism && pos.equals(target)) return null;
            if(SlopiumConfig.get().diagnostics) SlopiumStats.visibilityCells++;
            int mask=OccluderShapes.mask(world.getBlockState(pos),world,pos,eye,point);
            found[0]|=mask;
            if((mask&2)!=0 && entry.anyWitness==null) entry.anyWitness=pos.immutable();
            if((mask&1)!=0) { entry.witness=pos.immutable();return 15; }
            if((mask&2)!=0) {
                if(entry.wanted==2) return 10; // Opaque was not requested; do not traverse the factory behind the glass.
            }
            return null;
        },entry->12|found[0]);
        if(result<0) return null;
        e.pathValid=true; e.geometryGeneration=generation; e.traced=processed;
        return result;
    }
    public static String describe(BlockPos pos) {
        Vec3 p=Vec3.atCenterOf(pos);
        int x=(int)Math.floor(p.x*8),y=(int)Math.floor(p.y*8),z=(int)Math.floor(p.z*8);
        Entry e=find(slot(x,y,z,true),x,y,z,true);
        return e==null?"Pool: not requested": "Pool: opaque="+((e.knownMask&1)!=0?(e.result&1)!=0:"unknown")
            +" | any="+((e.knownMask&2)!=0?(e.result&2)!=0:"unknown")+" | queued="+e.queued
            +" | sample age="+(e.known?Slopium.frame()-e.sampled:"never")+" frames | blocker="+e.witness+" | any blocker="+e.anyWitness;
    }
}
