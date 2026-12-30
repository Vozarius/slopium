package dev.slopium.smoke;
import dev.slopium.client.*;
import dev.slopium.visibility.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.lang.reflect.Field;

final class SmokeVisibilityPoolChecks {
    static void pump(Field frame,Vec3 eye) throws ReflectiveOperationException {
        for(int i=0;i<8;i++){frame.setLong(null,frame.getLong(null)+1);VisibilityPool.process(eye);}
    }
    static void run(SmokeWallChecks.TestLevel level,Field frame) throws ReflectiveOperationException {
        VisibilityPool.clear();level.loaded=true;
        var eye=new Vec3(3.75,.5,.5);var target=new BlockPos(5,0,0);
        level.wall=Blocks.STONE.defaultBlockState();WallOcclusion.invalidate();
        // Same spatial bucket (8245), opposite sides of the test wall.
        Vec3 front=new Vec3(2.28,.28,3.4), back=new Vec3(5.03,.15,.53);
        VisibilityPool.read(front,eye,false,false);
        VisibilityPool.read(back,eye,false,false);
        pump(frame,eye);
        if(VisibilityPool.size()!=2 || !Boolean.FALSE.equals(VisibilityPool.read(front,eye,false,false))
                || !Boolean.TRUE.equals(VisibilityPool.read(back,eye,false,false)))
            throw new AssertionError("Visibility hash collision shared an answer");
        frame.setLong(null,frame.getLong(null)+121);
        VisibilityPool.read(front,eye,false,false);
        pump(frame,eye);
        if(VisibilityPool.size()!=1 || !Boolean.FALSE.equals(VisibilityPool.read(front,eye,false,false)))
            throw new AssertionError("Visibility chain lost survivor on sweep");
        VisibilityPool.clear();
        long rays=SlopiumStats.visibilityRays;
        if(CreateOcclusion.decision(target,eye,false,true)!=null||CreateOcclusion.decision(target,eye,true,true)!=null)
            throw new AssertionError("Unsampled object has a result");
        if(rays!=SlopiumStats.visibilityRays)throw new AssertionError("A reader performed geometry tracing");
        pump(frame,eye);
        if(!CreateOcclusion.hidden(target,eye,false)||!CreateOcclusion.hidden(target,eye,true))throw new AssertionError("Opaque wall did not classify both modes");
        if(SlopiumStats.visibilityRays!=rays+1)throw new AssertionError("Two modes performed separate traversals");
        var direct=new VisibilityPool.Handle(Vec3.atCenterOf(target));
        if(!Boolean.TRUE.equals(VisibilityPool.read(direct,eye,true)))throw new AssertionError("Direct BE reference did not share the pool entry");
        var modelBox=new net.minecraft.world.phys.AABB(5.25,.25,.25,5.75,.75,.75);
        if(!VisibilityPool.provesHidden(direct,eye,true,modelBox))throw new AssertionError("Fresh remembered wall did not prove model bounds");
        if(VisibilityPool.provesHidden(direct,new Vec3(6,.5,.5),true,modelBox))throw new AssertionError("Old hidden answer survived crossing the wall");
        if(VisibilityPool.provesHidden(direct,eye,true,new net.minecraft.world.phys.AABB(5.25,.25,.25,5.75,10,.75)))throw new AssertionError("One centre ray hid a partially exposed model");
        long hits=SlopiumStats.visibilityHits;
        for(int i=0;i<100;i++)if(!Boolean.TRUE.equals(VisibilityPool.read(direct,eye,true)))throw new AssertionError("Direct pool read changed");
        if(SlopiumStats.visibilityHits!=hits+100)throw new AssertionError("Direct references bypassed counters");
        VisibilityPool.clear();
        if(VisibilityPool.read(direct,eye,true)!=null)throw new AssertionError("Direct reference survived pool invalidation");
        pump(frame,eye);
        level.wall=Blocks.GLASS.defaultBlockState();WallOcclusion.invalidate();
        CreateOcclusion.hidden(target,eye,true);pump(frame,eye);
        if(CreateOcclusion.hidden(target,eye,false)||!CreateOcclusion.hidden(target,eye,true))throw new AssertionError("Glass did not separate modes");
        // No processor / exhausted frame budget: retain last answer, never oscillate to visible.
        rays=SlopiumStats.visibilityRays;
        for(int i=0;i<40;i++) {
            frame.setLong(null,frame.getLong(null)+1);
            if(!CreateOcclusion.hidden(target,new Vec3(3.75+i*.0001,.5,.5),true))throw new AssertionError("Deferred update revealed hidden target");
        }
        if(rays!=SlopiumStats.visibilityRays)throw new AssertionError("Deferred reader traced geometry");
        var crossed=new Vec3(6,.5,.5);CreateOcclusion.hidden(target,crossed,true);pump(frame,crossed);
        if(CreateOcclusion.hidden(target,crossed,true))throw new AssertionError("Fresh camera result failed to restore target");
        CreateOcclusion.hidden(target,eye,true);ParticleOcclusion.hidden(new Vec3(5.1,.5,.5),eye,true);pump(frame,eye);
        if(!CreateOcclusion.hidden(target,eye,true)||!ParticleOcclusion.hidden(new Vec3(5.1,.5,.5),eye,true))throw new AssertionError("Shared processor lost a consumer group");
        level.wall=Blocks.AIR.defaultBlockState();WallOcclusion.invalidate();CreateOcclusion.hidden(target,eye,true);pump(frame,eye);
        if(CreateOcclusion.hidden(target,eye,true))throw new AssertionError("Geometry change never restored target");
        level.loaded=false;WallOcclusion.invalidate();CreateOcclusion.hidden(target,eye,true);pump(frame,eye);
        if(CreateOcclusion.hidden(target,eye,true))throw new AssertionError("Unloaded geometry hidden");
        level.loaded=true;
        SmokeVisibilityReuseChecks.run(level,frame);
        seamAndGlass(level,frame);
        SmokeCameraChecks.run();
        // A full particle quota must not consume mechanism capacity or starve its queue.
        VisibilityPool.clear();level.wall=Blocks.GLASS.defaultBlockState();WallOcclusion.invalidate();
        for(int i=0;i<16384;i++) ParticleOcclusion.hidden(new Vec3(5+(i%64)/8.0,(i/64%64)/8.0,(i/4096)/8.0),eye,true);
        if(CreateOcclusion.decision(target,eye,true,true)!=null)throw new AssertionError("Particle quota consumed mechanism slot");
        pump(frame,eye);
        if(!CreateOcclusion.hidden(target,eye,true))throw new AssertionError("Particle flood starved mechanism");
        VisibilityPool.clear();
        if(java.util.Arrays.stream(net.minecraft.client.renderer.LevelRenderer.class.getDeclaredMethods()).noneMatch(m->m.getName().endsWith("slopium$visibilityFrame")))
            throw new AssertionError("Frame processor hook missing");
        com.mojang.logging.LogUtils.getLogger().info("SLOPIUM_SMOKE: shared pool: zero reader rays, both modes in one traversal, stable deferred results, camera/geometry refresh, particles and frame hook passed");
    }

    private static void seamAndGlass(SmokeWallChecks.TestLevel level, Field frame) throws ReflectiveOperationException {
        var eye=new Vec3(.5,.8,.5);
        var handle=new VisibilityPool.Handle(new Vec3(12.5,.5,.5));
        var box=new net.minecraft.world.phys.AABB(12,-.2,.1,13,1.9,.9);
        VisibilityPool.clear();
        level.wall=Blocks.GLASS.defaultBlockState();
        level.secondBlock=true;
        try {
            VisibilityPool.read(handle,eye,true);
            VisibilityPool.read(handle,eye,false);
            pump(frame,eye);
            if(!VisibilityPool.provesHidden(handle,eye,true,box) || VisibilityPool.provesHidden(handle,eye,false,box))
                throw new AssertionError("Glass seam or mixed blocker policy failed");
            var post=Blocks.GLASS_PANE.defaultBlockState();
            level.wall=post.setValue(net.minecraft.world.level.block.IronBarsBlock.NORTH,true)
                .setValue(net.minecraft.world.level.block.IronBarsBlock.SOUTH,true);
            VisibilityGeometry.invalidate(new BlockPos(4,0,0));
            if(!VisibilityPool.provesHidden(handle,eye,true,box) || VisibilityPool.provesHidden(handle,eye,false,box))
                throw new AssertionError("Connected panes did not cover seam in glass mode only");
            level.gap=true;
            VisibilityGeometry.invalidate(new BlockPos(4,1,0));
            if(VisibilityPool.provesHidden(handle,eye,true,box)) throw new AssertionError("Missing pane hid model");
            level.gap=false;
            level.wall=post;
            VisibilityGeometry.invalidate(new BlockPos(4,0,0));
            if(VisibilityPool.provesHidden(handle,eye,true,box)) throw new AssertionError("Single post filled a gap");
            level.wall=Blocks.GLASS.defaultBlockState();
            VisibilityGeometry.invalidate(new BlockPos(4,0,0));
            com.mojang.logging.LogUtils.getLogger().info("SLOPIUM_SMOKE: connected panes, missing pane and isolated post passed");
            var load=new Vec3(12.75,.95,.5);
            VisibilityPool.hiddenLoad(load,eye,true);
            pump(frame,eye);
            if(!VisibilityPool.hiddenLoad(load,eye,true))throw new AssertionError("Covered belt load was missed");
            level.gap=true;
            VisibilityGeometry.invalidate(new BlockPos(4,1,0));
            if(VisibilityPool.hiddenLoad(load,eye,true))throw new AssertionError("Load hidden through a new gap");
            if(VisibilityPool.provesHidden(handle,eye,true,box)) throw new AssertionError("Stale seam after opening window");
            level.gap=false;
            level.wall=Blocks.STONE.defaultBlockState();
            VisibilityGeometry.invalidate(new BlockPos(4,0,0));
            VisibilityPool.read(handle,eye,false);
            pump(frame,eye);
            if(!VisibilityPool.provesHidden(handle,eye,false,box)) throw new AssertionError("Opaque seam failed");
            if(!VisibilityPool.hiddenCracks(new BlockPos(12,0,0),eye)
                    || VisibilityPool.hiddenCracks(new BlockPos(12,0,0),new Vec3(11,.5,.5)))
                throw new AssertionError("Breaking overlay coverage or near guard failed");
            if(VisibilityPool.provesHidden(handle,new Vec3(9,.5,.5),false,box)) throw new AssertionError("Crossed wall still hides");
            com.mojang.logging.LogUtils.getLogger().info("SLOPIUM_SMOKE: mixed blockers, glass/stone seams, opening and crossing passed");
        } finally {
            level.secondBlock=false;
            level.gap=false;
            VisibilityPool.clear();
        }
    }
}
