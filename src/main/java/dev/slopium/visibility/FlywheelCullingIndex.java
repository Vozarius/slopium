package dev.slopium.visibility;

import dev.engine_room.flywheel.api.visual.*;
import dev.slopium.client.*;
import dev.slopium.mixin.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Worker threads publish lifecycle events; only the render thread consumes and changes instances. */
public final class FlywheelCullingIndex {
    private static final CullingWorkBudget BUDGET = new CullingWorkBudget(350_000,512,System::nanoTime);
    private static final CullingWorkBudget RESERVE = new CullingWorkBudget(60_000,32,System::nanoTime);
    private record Change(Visual visual, boolean add) {}
    private final ConcurrentLinkedQueue<Change> changes = new ConcurrentLinkedQueue<>();
    private final IdentityHashMap<Visual,Entry> entries = new IdentityHashMap<>();
    private final IdentityHashMap<BlockEntity,Entry> byBlock = new IdentityHashMap<>();
    private final Set<Entry> altered = Collections.newSetFromMap(new IdentityHashMap<>());
    private final RecheckQueue<Entry> due = new RecheckQueue<>();
    private Iterator<Entry> restoring;
    private final WindowPlane window = new WindowPlane();
    private final Map<BlockPos,ArrayList<Entry>> sections = new HashMap<>();
    private boolean windowChanged, directWindows;
    private int behindWindow;
    private net.minecraft.core.BlockPos focus;
    private net.minecraft.core.Direction.Axis normal;
    private Object world;
    private int policy=-1;
    private long selectionRevision=-1;
    private BlockEntity aimed;
    private net.minecraft.world.phys.Vec3 lastEye;
    private long lastCamera=Long.MIN_VALUE,lastGeometry=Long.MIN_VALUE;
    private int supported;
    private long pass, stableSince;
    private boolean nativeDepth, gpuModels, sharedAnimationProof, cameraDependentPass;

    private static final class Entry extends RecheckQueue.Node<Entry> {
        Visual stored;
        BlockEntityVisual<?> visual;
        BlockEntity block;
        VisualOcclusionState state;
        InstanceVisibility visibility;
        OwnedInstances owner;
        boolean alive=true, paused, supported, cameraDependent;
        BlockPos section;
        int slot=-1;
        boolean window;
        long checked=-1, lastPass=-1;
        // Only a previously proven full shadow can bypass an unrelated world edit.
        net.minecraft.world.phys.AABB proofBounds;
        long proofGeneration=-1, proofRevision, blockerColumn, targetColumn;
        String reason="not checked";
        Entry(Visual stored) { this.stored=stored; }
    }
    public void add(Visual visual) { if(visual instanceof BlockEntityVisual<?>) changes.add(new Change(visual,true)); }
    public void remove(Visual visual) { if(visual instanceof BlockEntityVisual<?>) changes.add(new Change(visual,false)); }
    public void clear() { changes.add(new Change(null,false)); }
    public int tracked() { return entries.size(); }
    public int supported() { return supported; }
    public int altered() { return altered.size(); }
    public boolean restoring() { return restoring!=null; }

    private static Visual unwrap(Visual visual) {
        for(int i=0;i<8;i++) {
            if(!(visual instanceof WrappedVisualAccess wrapper)) return visual;
            Visual next=wrapper.slopium$delegateVisual();
            if(next==null || next==visual) return null;
            visual=next;
        }
        return null;
    }
    private void register(Visual stored) {
        if(entries.containsKey(stored)) return;
        Entry e=new Entry(stored);e.owner=OwnedInstances.get(stored);
        Visual inner=unwrap(stored);
        if(inner instanceof VisualBlockEntityAccess access) {
            e.block=access.slopium$getBlockEntity();
        }
        if(e.owner!=null)e.block=e.owner.block;
        if(e.block!=null)byBlock.put(e.block,e);
        if(e.owner!=null&&stored instanceof BlockEntityVisual<?> visual&&e.block!=null){
            e.visual=visual;e.state=e.owner;e.supported=true;supported++;due.add(e,0,RecheckQueue.Delay.NEW);
        } else
        if(inner instanceof BlockEntityVisual<?> visual && inner instanceof VisualOcclusionState state
                && e.block!=null) {
            e.visual=visual; e.state=state; e.supported=true; supported++;
            due.add(e,0,RecheckQueue.Delay.NEW);
        }
        if(e.supported) {
            var pos=e.block.getBlockPos();
            e.targetColumn=column(pos);
            e.section=new BlockPos(pos.getX()&~15,pos.getY()&~15,pos.getZ()&~15);
            var group=sections.computeIfAbsent(e.section,k->new ArrayList<>());
            e.slot=group.size();
            group.add(e);
        }
        entries.put(stored,e);
        if(SlopiumConfig.get().diagnostics) {
            SlopiumStats.flywheelRegistered++;
            if(stored instanceof WrappedVisualAccess) SlopiumStats.flywheelVisualsWrapped++;
            if(!e.supported) SlopiumStats.flywheelVisualsUnsupported++;
        }
    }
    private void unregister(Visual stored) {
        Entry e=entries.remove(stored);
        if(e==null) return;
        if(e.slot>=0) {
            var dense=sections.get(e.section);
            var tail=dense.removeLast();
            if(dense.isEmpty()) sections.remove(e.section);
            if(tail!=e) { dense.set(e.slot,tail); tail.slot=e.slot; }
        }
        setWindow(e,false);
        e.alive=false;OwnedInstances.remove(stored);
        if(e.supported) due.remove(e);
        if(e.block!=null) byBlock.remove(e.block,e);
        if(e.supported) supported--;
        altered.remove(e); // Flywheel deleted these instances; never restore them.
    }
    private void setWindow(Entry e, boolean hidden) {
        if(e.window!=hidden) { behindWindow+=hidden?1:-1; e.window=hidden; }
    }

    // One shared projection for a nearby window. Retain the plane across a turn:
    // looking away cannot by itself invalidate an occlusion proof.
    private RoomSections.Mask room;
    private void focusWindow(Minecraft mc, net.minecraft.world.phys.Vec3 eye, boolean enabled) {
        windowChanged=false;
        if(!enabled || mc.level==null || mc.player==null || SableGuard.protects(mc.level,net.minecraft.core.BlockPos.containing(eye))) {
            windowChanged=window.active();
            window.clear(); focus=null;
            return;
        }
        // The player's pick can end before the window. Probe only loaded cells, once
        // per changed view and only on a miss, never once per mechanism.
        var pick=mc.hitResult;
        if ((pick==null || pick.getType()==net.minecraft.world.phys.HitResult.Type.MISS)
                && (lastCamera!=VisibilityPool.cameraRevision() || lastGeometry!=WallOcclusion.epoch() || !eye.equals(lastEye))) {
            var end=eye.add(new net.minecraft.world.phys.Vec3(mc.gameRenderer.getMainCamera().getLookVector()).scale(12));
            pick=net.minecraft.world.level.BlockGetter.traverseBlocks(eye,end,mc.level,(level,pos)->{
                if(!level.hasChunkAt(pos)) return net.minecraft.world.phys.BlockHitResult.miss(end,net.minecraft.core.Direction.UP,pos);
                var state=level.getBlockState(pos);
                if(state.isAir()) return null;
                return state.getShape(level,pos).clip(eye,end,pos);
            },level->null);
        }
        if(pick instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK
                && hit.getBlockPos().distToCenterSqr(eye)<=144) {
            var state=mc.level.getBlockState(hit.getBlockPos());
            if(!state.canOcclude() && !state.isAir() && state.getFluidState().isEmpty()) {
                focus=hit.getBlockPos().immutable(); normal=hit.getDirection().getAxis();
            }
        }
        if(focus==null || focus.distToCenterSqr(eye)>144) {
            windowChanged=window.active();
            window.clear(); focus=null;
        } else windowChanged=window.update(mc.level,focus,normal,eye);
    }

    private boolean coveredCandidate(Entry e, net.minecraft.world.phys.Vec3 eye) {
        var pos=e.block.getBlockPos();
        double distance=pos.distToCenterSqr(eye);
        return distance<=128*128 && distance>.0001 && window.covers(CreateWallControl.bounds(e.block));
    }

    private static long column(BlockPos pos) {
        return ChunkPos.asLong(pos.getX() >> 4,pos.getZ() >> 4);
    }

    // WindowPlane tracks its own four columns. A single-block proof also
    // depends on the neighbouring slice, covered by invalidate's two-block halo.
    private boolean unchangedShadow(Entry e, long generation) {
        return e.proofGeneration==generation && !SableGuard.failed()
            && VisibilityGeometry.version(e.targetColumn)<=e.proofRevision
            && (e.window || VisibilityGeometry.version(e.blockerColumn)<=e.proofRevision);
    }

    private void restore(Entry e) {
        e.proofGeneration=-1;
        setWindow(e,false);
        if(e.visibility!=null) { e.visibility.restore(); e.visibility=null; }
        e.paused=false;e.cameraDependent=false;
        if(e.state!=null) e.state.slopium$setOccluded(false,Slopium.frame());
        e.reason="restored after world/settings change";
    }
    public void frame() { frame(false); }
    public void frame(boolean nativeDepth) {
        var c=SlopiumConfig.get();
        this.nativeDepth=nativeDepth;
        gpuModels=c.enabled && ProcessedBlocks.all() && c.occludeFlywheel && nativeDepth && (!c.flywheelAnyBlock||GpuGlassDepth.available());
        sharedAnimationProof=c.occludeFlywheel && !gpuModels && c.animationAnyBlock==c.flywheelAnyBlock;
        // Indirect draws already clip on the GPU. When animation shares the
        // wall proof, neither decision consumes a second CPU frustum test.
        cameraDependentPass=c.cameraCulling && (!nativeDepth ||
            (c.occludeCreateAnimations && !c.freezeCreateAnimations && !sharedAnimationProof));
        // In dense indirect scenes a second CPU sweep of opaque terrain costs
        // more than the native depth pass. Keep the explicit glass mask, but
        // don't enqueue thousands of rays to reproduce the GPU's decisions.
        directWindows=nativeDepth && sharedAnimationProof && c.flywheelAnyBlock
            && c.cameraCulling && c.occludeCreateAnimations && c.throttleCreateVisuals
            && !c.disableFlywheelRendering && !c.freezeCreateAnimations
            && entries.size()>=(directWindows ? 3072 : 4096);
        SlopiumStats.directWindows=directWindows;
        SlopiumStats.flywheelNativeDepth=nativeDepth;
        SlopiumStats.flywheelGpuModels=gpuModels;
        boolean active=c.enabled&&(c.disableFlywheelRendering||(c.occludeFlywheel&&!gpuModels)||c.occludeCreateAnimations||c.freezeCreateAnimations||(c.cameraCulling&&!nativeDepth));
        if(!active && altered.isEmpty() && changes.isEmpty()) return;
        long started=System.nanoTime(), frame=Slopium.frame();
        pass++;
        BUDGET.begin(frame);
        boolean reserved=false;
        long visibleThrough=frame, ownedThrough=frame;
        var mc=Minecraft.getInstance();
        int nextPolicy=(c.enabled?1:0)|(c.occludeFlywheel?2:0)|(c.occludeCreateAnimations?4:0)|(c.freezeCreateAnimations?8:0)
            |(c.flywheelAnyBlock?16:0)|(c.animationAnyBlock?32:0)|(nativeDepth?64:0)|(gpuModels?128:0)|(c.cameraCulling?256:0)|(c.disableFlywheelRendering?512:0)|(c.visibleSections?1024:0)|(directWindows?2048:0);
        try {
            if(policy!=nextPolicy || world!=mc.level || selectionRevision!=ProcessedBlocks.revision()) {
                focus=null;window.clear();
                stableSince=frame;
                policy=nextPolicy;world=mc.level;selectionRevision=ProcessedBlocks.revision();
                if(restoring==null && !altered.isEmpty()) restoring=altered.iterator();
            }
            // Only settings/world changes restore all instances. Camera movement is handled by the shared pool.
            while(restoring!=null && restoring.hasNext() && BUDGET.take()) {
                restore(restoring.next()); restoring.remove();
            }
            if(restoring!=null) {
                if(restoring.hasNext()) return;
                restoring=null;
            }
            // Reveal before the slow hide queue. This only touches previously altered visuals,
            // reuses one blocker per pool entry and never walks world voxels or waits for a ray budget.
            var eye=mc.gameRenderer.getMainCamera().getPosition();
            long camera=VisibilityPool.cameraRevision(),geometry=WallOcclusion.epoch();
            boolean moved=!eye.equals(lastEye);
            focusWindow(mc,eye,active && c.occludeFlywheel && c.flywheelAnyBlock && !gpuModels
                && !c.disableFlywheelRendering && nativeDepth);
            // Native depth already handles opaque walls. Only supplement it
            // when the glass rule closes a view which remains open for terrain.
            var nextRoom=directWindows && c.roomSections && RoomSections.current(false)==null
                    ? RoomSections.current(c.flywheelAnyBlock) : null;
            if(nextRoom!=room){room=nextRoom;windowChanged=true;}
            boolean sceneChanged=moved||windowChanged||geometry!=lastGeometry;
            // No new rays for a stable, already visible model every 20 frames.
            // Keep the first refresh after the last edit (the ray is asynchronous).
            // A new eye, policy, camera or world edit wakes the original queue immediately.
            if(sceneChanged || camera!=lastCamera || !sharedAnimationProof || !nativeDepth
                    || c.disableFlywheelRendering || c.freezeCreateAnimations || !SableGuard.columnBounds())
                stableSince=frame;
            visibleThrough=Math.min(frame,Math.max(stableSince+RecheckQueue.Delay.VISIBLE.frames,frame-60));
            // OwnedInstances.track hides new and transferred handles immediately.
            // A frozen owner with a proven shadow needs only a maintenance sweep.
            // Camera/geometry changes still reveal synchronously before this queue.
            if(!moved && !windowChanged && sharedAnimationProof && nativeDepth
                    && !cameraDependentPass && SableGuard.columnBounds() && !SableGuard.failed())
                ownedThrough=frame-40;
            boolean needsReveal=(!c.disableFlywheelRendering&&((c.occludeFlywheel&&!gpuModels)||(c.cameraCulling&&!nativeDepth)))
                ||(c.occludeCreateAnimations&&!c.freezeCreateAnimations);
            if(needsReveal&&(sceneChanged||(cameraDependentPass&&camera!=lastCamera))){
                long generation=VisibilityGeometry.generation();
                boolean localEdit=!moved && !windowChanged && !cameraDependentPass
                    && geometry!=lastGeometry && mc.player!=null && sharedAnimationProof
                    && SableGuard.columnBounds() && !SableGuard.protects(mc.level,BlockPos.containing(eye));
                var it=altered.iterator();
                while(it.hasNext()){
                    Entry e=it.next();
                    if(!sceneChanged&&!e.cameraDependent)continue;
                    if(localEdit && e.block.getLevel()==mc.level && unchangedShadow(e,generation)
                            && e.proofBounds==CreateWallControl.bounds(e.block)) continue;
                    evaluate(e,c,frame,true);
                    if(e.visibility==null&&!e.paused)it.remove();
                    // Keep its existing hide-queue slot. Revealing needs no reordering.
                }
            }
            lastEye=eye;lastCamera=camera;lastGeometry=geometry;
            // A moving camera may exhaust the time budget on mandatory reveals alone.
            // Keep a small, separately bounded share for new and removed visuals.
            RESERVE.begin(frame);
            reserved=true;
            for(int i=0;i<128 && !changes.isEmpty() && (BUDGET.take() || i<16 && RESERVE.take());i++) {
                Change change=changes.poll();
                if(change.visual==null) {
                    for(var key:entries.keySet())OwnedInstances.remove(key);
                    entries.clear();byBlock.clear();altered.clear();due.clear();sections.clear();behindWindow=supported=0;
                } else if(change.add) register(change.visual); else unregister(change.visual);
            }
            if(!active) return;
            // Prioritize an aimed mechanism, but never flash it on in explicit full-hide/freeze modes.
            BlockEntity target=mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit && mc.level!=null
                ? mc.level.getBlockEntity(hit.getBlockPos()) : null;
            if(target!=aimed && target!=null && !c.disableFlywheelRendering && !c.freezeCreateAnimations) {
                Entry e=byBlock.get(target);
                if(e!=null && altered.contains(e)) {
                    restore(e);altered.remove(e);
                }
            }
            aimed=target;
            // New camera-side window proofs bypass the 20-frame background queue.
            // No ray per visual. Entries retain their normal refresh slots.
            if(window.active() && (moved||windowChanged)) {
                for(var group:sections.entrySet()) {
                    if(c.spatialCulling && !window.intersectsSection(group.getKey())) continue;
                    var dense=group.getValue();
                    for(int i=0;i<dense.size();i++) {
                        Entry e=dense.get(i);
                        // The reveal pass already projected every altered visual for this view.
                        if(e.lastPass==pass || e.block.getLevel()!=mc.level || !window.candidate(e.block.getBlockPos())) continue;
                        if(c.diagnostics) SlopiumStats.windowChecks++;
                        // A missed window projection is not a reason to run the full
                        // owner/animation path or queue another ray outside its budget.
                        evaluate(e,c,frame,false,true);
                    }
                }
            }
            if(directWindows && !window.active() && room==null) return;
            Entry e;
            while((e=due.ready(frame,visibleThrough,ownedThrough))!=null && (BUDGET.take() || RESERVE.take())) {
                due.remove(e);
                if(!e.alive) continue;
                evaluate(e,c,frame,false);
                due.add(e,frame,e.reason.equals("deferred") ? RecheckQueue.Delay.RETRY
                    : e.owner!=null && e.visibility!=null && e.paused && e.proofGeneration!=-1 ? RecheckQueue.Delay.OWNED
                    : e.visibility!=null || e.paused ? RecheckQueue.Delay.HIDDEN : RecheckQueue.Delay.VISIBLE);
            }
        } finally {
            if(reserved) RESERVE.end();
            BUDGET.end();
            if(c.diagnostics) {
                long elapsed=System.nanoTime()-started;
                SlopiumStats.flywheelCullPasses++;
                SlopiumStats.flywheelCullNanos+=elapsed;
                SlopiumStats.flywheelCullMaxNanos=Math.max(SlopiumStats.flywheelCullMaxNanos,elapsed);
                SlopiumStats.windowActive=window.active();
                SlopiumStats.windowHidden=behindWindow;
                SlopiumStats.flywheelTracked=entries.size();SlopiumStats.flywheelSupported=supported;
                SlopiumStats.flywheelAltered=altered.size();
                if(restoring!=null || ((!directWindows || window.active()) && due.ready(frame,visibleThrough,ownedThrough)!=null) || !changes.isEmpty()) SlopiumStats.flywheelBudgetYields++;
            }
        }
    }
    private void evaluate(Entry e,SlopiumConfig c,long frame,boolean reveal) {
        evaluate(e,c,frame,reveal,false);
    }
    private void evaluate(Entry e,SlopiumConfig c,long frame,boolean reveal,boolean windowOnly) {
        if(!ProcessedBlocks.allows(e.block)){restore(e);if(!reveal)altered.remove(e);e.reason="excluded by block filter";return;}
        if(c.diagnostics) SlopiumStats.flywheelVisualsChecked++;
        var mc=Minecraft.getInstance();
        if(e.block.getLevel()!=mc.level || mc.level==null
                || (e.block instanceof com.simibubi.create.foundation.blockEntity.SmartBlockEntity smart && smart.isVirtual())
                || SableGuard.protects(mc.level,e.block.getBlockPos())) {
            restore(e);if(!reveal)altered.remove(e);e.reason="protected world / virtual block";return;
        }
        boolean outside=cameraDependentPass && CreateWallControl.outsideChecked(e.block);
        e.cameraDependent=outside;
        boolean throughWindow=(windowOnly || window.active() && window.candidate(e.block.getBlockPos()))
            && coveredCandidate(e,mc.gameRenderer.getMainCamera().getPosition())
            && !(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK && hit.getBlockPos().equals(e.block.getBlockPos()));
        if(!throughWindow && room!=null && room.excludes(CreateWallControl.bounds(e.block))
                && !(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit && hit.getBlockPos().equals(e.block.getBlockPos()))) {
            throughWindow=true;
            RoomSections.hidden++;
        }
        if(windowOnly && !throughWindow) return;
        if(throughWindow && !e.window && c.diagnostics) SlopiumStats.windowHits++;
        setWindow(e,throughWindow);
        Boolean hidden=throughWindow||c.disableFlywheelRendering?Boolean.TRUE:outside&&!nativeDepth?Boolean.TRUE:c.occludeFlywheel&&!gpuModels&&!directWindows?CreateWallControl.modelChecked(e.block,c.flywheelAnyBlock,false):Boolean.FALSE;
        final Boolean paused;
        if(c.freezeCreateAnimations) {
            paused=Boolean.TRUE; // Protected and virtual blocks returned above.
        } else if(c.occludeCreateAnimations) {
            // Preserve null (deferred). Mixing primitive boolean and Boolean in a ternary unboxes it.
            paused=sharedAnimationProof
                ?hidden:CreateWallControl.modelChecked(e.block,c.animationAnyBlock,outside);
        } else { paused=Boolean.FALSE; }
        e.checked=frame;
        e.lastPass=pass;
        e.proofGeneration=-1;
        if(sharedAnimationProof && nativeDepth && !c.disableFlywheelRendering && Boolean.TRUE.equals(hidden)
                && SableGuard.columnBounds() && !SableGuard.failed()) {
            var blocker=throughWindow ? null : VisibilityPool.witness(((TrackedBlockEntity)e.block).slopium$visibility(),c.flywheelAnyBlock);
            if(throughWindow || blocker!=null) {
                if(blocker!=null) e.blockerColumn=column(blocker);
                e.proofBounds=CreateWallControl.bounds(e.block);
                e.proofGeneration=VisibilityGeometry.generation();
                e.proofRevision=VisibilityGeometry.revision();
            }
        }
        boolean deferred=hidden==null||paused==null;
        if(hidden==null)hidden=false;
        // Never keep a stale model/CPU pause merely because the background trace queue is busy.
        boolean pause=Boolean.TRUE.equals(paused);
        e.reason=throughWindow?(room!=null?"room/window":"window"):deferred?"deferred":hidden?"hidden":pause?"animation paused":"visible / protected";
        // An owner retains its state until explicitly restored. Fallback visuals
        // still refresh on schedule, including external replacement instances.
        if (e.paused!=pause || !reveal && e.owner==null) {
            e.state.slopium$setOccludedUntil(pause,frame,Long.MAX_VALUE);
            e.paused=pause;
        }
        if(hidden && (!reveal || throughWindow || e.visibility!=null)) {
            boolean refresh=!reveal || e.visibility==null;
            if(e.visibility==null) e.visibility=new InstanceVisibility();
            int count=!refresh?0:e.owner==null?e.visibility.hide(e.visual):e.visibility.hide(e.owner);
            if(c.diagnostics) SlopiumStats.wallFlywheelInstancesHidden+=count;
        } else if(!hidden&&e.visibility!=null) { e.visibility.restore();e.visibility=null; }
        if(!reveal){if(e.visibility!=null||e.paused) altered.add(e);else altered.remove(e);}
    }
    public String describe(BlockEntity block) {
        Entry e=byBlock.get(block);
        if(e==null) return "Flywheel: not registered yet / no visual";
        String renderer=nativeDepth?"indirect (native GPU depth)":"CPU fallback";
        String modelPolicy=directWindows?"native GPU + nearby window mask":gpuModels?"native GPU; GPU result not read back":"Slopium CPU / settings";
        Visual inner=unwrap(e.stored);
        return "Flywheel: backend="+renderer+" | models="+modelPolicy+" | "+(inner==null?"unknown wrapper":inner.getClass().getName())+" | supported="+e.supported
            +" | state="+e.reason+" | age="+(e.checked<0?"never":Slopium.frame()-e.checked)+" frames";
    }
}
