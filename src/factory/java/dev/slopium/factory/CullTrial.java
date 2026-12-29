package dev.slopium.factory;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Same camera, same world. Change only Slopium's Flywheel wall and animation tests. */
final class CullTrial implements AutoCloseable {
    private static final boolean[] ON={true,false,false,true,false,true,true,false};
    static final int SECONDS=8*ON.length;
    private static final BlockPos CENTER=new BlockPos(47,223,124);
    private final Object config;
    private final int phase;
    private final Vec3 eye;
    private int group;

    static void wall(Minecraft mc,Block block) {
        Block old=block==Blocks.STONE?Blocks.AIR:block==Blocks.GLASS?Blocks.STONE:Blocks.GLASS;
        for(int i=-4;i<=4;i++) for(int j=-4;j<=4;j++) {
            var p=CENTER.offset(i,0,j);
            if(!mc.level.hasChunkAt(p) || !mc.level.getBlockState(p).is(old))
                throw new AssertionError("Unexpected client fixture at "+p);
            mc.level.setBlock(p,block.defaultBlockState(),18);
        }
    }

    CullTrial(Minecraft mc,int phase) throws ReflectiveOperationException {
        this.phase=phase;
        eye=mc.gameRenderer.getMainCamera().getPosition();
        config=Class.forName("dev.slopium.client.SlopiumConfig").getMethod("get").invoke(null);
        for(String key:new String[]{"occludeFlywheel","occludeCreateAnimations","cameraCulling","flywheelAnyBlock"})
            if(!config.getClass().getField(key).getBoolean(config)) throw new AssertionError(key);
        next();
    }
    void record(Minecraft mc,long elapsed) throws ReflectiveOperationException {
        var camera=mc.gameRenderer.getMainCamera();
        if(!eye.equals(camera.getPosition()) || Math.abs(camera.getXRot()-(phase==2?10:90))>.01)
            throw new AssertionError("Camera moved during culling test");
        if(group<ON.length-1 && elapsed>=8_000_000_000L*(group+1)) {
            group++;
            next();
        }
    }
    private void next() throws ReflectiveOperationException {
        apply(ON[group]);
        Class.forName("dev.slopium.client.Telemetry").getMethod("command",String.class).invoke(null,"mark");
        LogUtils.getLogger().info("FACTORY wallTest phase={} window={} on={} eye={}",phase,group,ON[group],eye);
    }
    private void apply(boolean state) throws ReflectiveOperationException {
        for(String key:new String[]{"occludeFlywheel","occludeCreateAnimations"})
            config.getClass().getField(key).setBoolean(config,state);
    }
    public void close() {
        try { apply(true); }
        catch(ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }
}
