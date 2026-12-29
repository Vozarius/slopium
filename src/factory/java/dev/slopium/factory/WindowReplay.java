package dev.slopium.factory;

import com.mojang.logging.LogUtils;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.impl.visualization.VisualManagerImpl;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;

/** Only after the last timed frame. No packets, server edits or chunk requests. */
final class WindowReplay {
    private static Object field(Object o,String name) throws ReflectiveOperationException {
        var f=o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
    static void verify(Minecraft mc) throws ReflectiveOperationException {
        var manager=VisualizationManager.getOrThrow(mc.level);
        var storage=((VisualManagerImpl<?,?>)manager.blockEntities()).getStorage();
        var index=Class.forName("dev.slopium.visibility.CullingStorage").getMethod("slopium$cullingIndex").invoke(storage);
        var check=index.getClass().getMethod("frame",boolean.class);
        var camera=mc.gameRenderer.getMainCamera();
        var move=camera.getClass().getDeclaredMethod("setPosition",double.class,double.class,double.class);
        move.setAccessible(true);
        var old=camera.getPosition();
        var pick=mc.hitResult;
        for(boolean thin:new boolean[]{false,true}) {
            var p=thin?new BlockPos(25,214,124):new BlockPos(47,223,124);
            var positions=new ArrayList<BlockPos>();
            var state=thin?Blocks.GLASS_PANE.defaultBlockState().setValue(IronBarsBlock.NORTH,true)
                .setValue(IronBarsBlock.SOUTH,true):Blocks.GLASS.defaultBlockState();
            for(int i=-4;i<=4;i++) for(int j=-4;j<=4;j++) {
                var cell=thin?p.offset(0,i,j):p.offset(i,0,j);
                if(!mc.level.hasChunkAt(cell) || !mc.level.getBlockState(cell).is(Blocks.AIR))
                    throw new AssertionError("Expected loaded empty fixture at "+cell);
                positions.add(cell);
            }
            try {
                for(var cell:positions) mc.level.setBlock(cell,state,18);
                var eye=Vec3.atCenterOf(p).add(thin?-1.5:0,thin?1.8:2,0);
                move.invoke(camera,eye.x,eye.y,eye.z);
                mc.hitResult=new BlockHitResult(Vec3.atCenterOf(p),thin?Direction.WEST:Direction.UP,p,false);
                long started=System.nanoTime();
                check.invoke(index,true);
                long elapsed=System.nanoTime()-started;
                int hidden=(int)field(index,"behindWindow"), instances=0;
                var saved=new java.util.IdentityHashMap<Object,ArrayList<dev.engine_room.flywheel.backend.engine.InstanceHandleImpl<?>>>();
                for(var entry:(java.util.List<?>)field(index,"dense")) {
                    if(!(boolean)field(entry,"window")) continue;
                    var visibility=field(entry,"visibility");
                    if(visibility==null) throw new AssertionError("Missing hide for covered visual");
                    Object owner=field(visibility,"owner");
                    if(owner==null || field(owner,"live")==null) continue;
                    for(var model:((java.util.Map<?,?>)field(owner,"live")).values()) {
                        var handle=((dev.engine_room.flywheel.api.instance.Instance)model).handle();
                        if(!(boolean)handle.getClass().getMethod("slopium$hidden").invoke(handle)) continue;
                        if(!(handle instanceof dev.engine_room.flywheel.backend.engine.InstanceHandleImpl<?> h)
                                || h.state==null || !h.state.getClass().getSimpleName().contains("Hidden"))
                            throw new AssertionError("Unexpected Flywheel handle "+handle);
                        saved.computeIfAbsent(entry,ignored->new ArrayList<>()).add(h);
                        instances++;
                    }
                }
                LogUtils.getLogger().info("FACTORY window thin={} firstVisuals={} actualHiddenHandles={} firstUs={}",
                    thin,hidden,instances,elapsed/1000);
                if(hidden==0 || instances==0) throw new AssertionError("Empty window replay");
                // Keep the eye fixed. Neither a remote edit nor a dirty column
                // with identical coverage should restart the entire window pass.
                var stats=Class.forName("dev.slopium.client.SlopiumStats");
                var checks=stats.getField("windowChecks");
                var invalidate=Class.forName("dev.slopium.visibility.VisibilityGeometry").getMethod("invalidate",BlockPos.class);
                for(var dirty:new BlockPos[]{p.offset(1024,0,0),p.below(32)}) {
                    long previous=checks.getLong(null);
                    invalidate.invoke(null,dirty);
                    check.invoke(index,true);
                    if(checks.getLong(null)!=previous || (int)field(index,"behindWindow")!=hidden)
                        throw new AssertionError("Unchanged window projection rebuilt");
                }
                LogUtils.getLogger().info("FACTORY unchanged wall survived remote and same-column edits");
                mc.level.setBlock(p,Blocks.AIR.defaultBlockState(),18);
                check.invoke(index,true);
                if((int)field(index,"behindWindow")!=0) throw new AssertionError("Removed window retained");
                int returned=0, blocked=0;
                var proof=Class.forName("dev.slopium.visibility.CreateWallControl").getMethod("modelDecision",
                    net.minecraft.world.level.block.entity.BlockEntity.class,boolean.class,boolean.class);
                for(var group:saved.entrySet()) {
                    // A second independent blocker, such as a roof, may still hide a model.
                    if(field(group.getKey(),"visibility")!=null) {
                        var block=(net.minecraft.world.level.block.entity.BlockEntity)field(group.getKey(),"block");
                        if(!Boolean.TRUE.equals(proof.invoke(null,block,true,false)))
                            throw new AssertionError("Stale window hide without a remaining blocker");
                        blocked+=group.getValue().size();
                        continue;
                    }
                    for(var handle:group.getValue()) {
                        if(handle.state==null || !handle.state.getClass().getSimpleName().equals("InstancePage"))
                            throw new AssertionError("Live instance not restored after opening");
                        returned++;
                    }
                }
                LogUtils.getLogger().info("FACTORY window thin={} opening invalidated on first check, restored={}",thin,returned);
                if(returned==0 || returned+blocked!=instances) throw new AssertionError("Unaccounted handles");
                LogUtils.getLogger().info("FACTORY other confirmed blockers after opening={}",blocked);
                if(blocked>0) {
                    // Once the last proof is gone no hidden handles may survive.
                    Class.forName("dev.slopium.visibility.VisibilityPool").getMethod("clear").invoke(null);
                    Class.forName("dev.slopium.visibility.WallOcclusion").getMethod("invalidate").invoke(null);
                    check.invoke(index,true);
                    for(var group:saved.values()) for(var handle:group)
                        if(handle.state==null || !handle.state.getClass().getSimpleName().equals("InstancePage"))
                            throw new AssertionError("Retained after last proof disappeared");
                    LogUtils.getLogger().info("FACTORY all saved instances live after clearing independent proofs");
                }
            } finally {
                for(var cell:positions) mc.level.setBlock(cell,Blocks.AIR.defaultBlockState(),18);
                move.invoke(camera,old.x,old.y,old.z);
                mc.hitResult=pick;
                check.invoke(index,true);
            }
        }
    }
}
