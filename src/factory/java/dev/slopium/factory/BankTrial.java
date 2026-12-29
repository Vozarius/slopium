package dev.slopium.factory;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;

/** Balanced four-mode experiment. Each scene uses every combination in both halves. */
final class BankTrial implements AutoCloseable {
    private static final int[] ORDER={0,1,3,2,1,2,0,3,2,3,1,0};
    static final int SECONDS=6*ORDER.length;
    private final Object config;
    private final java.lang.reflect.Field bank, budget;
    private final boolean originalBank;
    private final int originalBudget, phase;
    private final net.minecraft.world.phys.Vec3 eye;
    private int group;

    BankTrial(Minecraft mc,int phase) throws ReflectiveOperationException {
        this.phase=phase;
        eye=mc.gameRenderer.getMainCamera().getPosition();
        config=Class.forName("dev.slopium.client.SlopiumConfig").getMethod("get").invoke(null);
        bank=config.getClass().getField("tickerBank");
        budget=config.getClass().getField("createVisualBudgetUs");
        originalBank=bank.getBoolean(config);
        originalBudget=budget.getInt(config);
        for(String key:new String[]{"batchCreateTicks","distanceCreateTicks","throttleCreateVisuals","occludeFlywheel"})
            if(!config.getClass().getField(key).getBoolean(config)) throw new AssertionError(key);
        next();
    }

    void record(Minecraft mc,long elapsed) throws ReflectiveOperationException {
        var camera=mc.gameRenderer.getMainCamera();
        if(!eye.equals(camera.getPosition()) || Math.abs(camera.getXRot()-10)>.01 || Math.abs(camera.getYRot()+90)>.01)
            throw new AssertionError("Unexpected view in bank trial");
        if(group<ORDER.length-1 && elapsed>=6_000_000_000L*(group+1)) {
            group++;
            next();
        }
    }

    private void next() throws ReflectiveOperationException {
        int mode=ORDER[group]^phase;
        bank.setBoolean(config,(mode&1)!=0);
        budget.setInt(config,(mode&2)!=0 ? 100 : 0);
        Class.forName("dev.slopium.client.Telemetry").getMethod("command",String.class).invoke(null,"mark");
        LogUtils.getLogger().info("FACTORY bank phase={} window={} mode={} eye={}",phase,group,mode,eye);
    }
    public void close() {
        try {
            bank.setBoolean(config,originalBank);
            budget.setInt(config,originalBudget);
        } catch(ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }
}
