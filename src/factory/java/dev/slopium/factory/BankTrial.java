package dev.slopium.factory;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;

/** Balanced eight-mode experiment. Each scene uses every combination in both halves. */
final class BankTrial implements AutoCloseable {
    static final boolean PARTICLES=Boolean.getBoolean("slopium.factoryParticleAB");
    private static final int[] ORDER={7,0,3,4,1,6,5,2,4,3,6,1,2,5,0,7};
    static final int SECONDS=6*ORDER.length;
    private final Object config;
    private final java.lang.reflect.Field bank, budget, distant;
    private final boolean originalBank,originalDistant;
    private final int originalBudget;
    private final int phase;
    private final net.minecraft.world.phys.Vec3 eye;
    private int group;

    BankTrial(Minecraft mc,int phase) throws ReflectiveOperationException {
        this.phase=phase;
        eye=mc.gameRenderer.getMainCamera().getPosition();
        config=Class.forName("dev.slopium.client.SlopiumConfig").getMethod("get").invoke(null);
        bank=config.getClass().getField(PARTICLES?"cacheParticleSpace":"tickerBank");
        if(PARTICLES && !config.getClass().getField("tickerBank").getBoolean(config))
            throw new AssertionError("Indexed ticker must stay enabled");
        budget=config.getClass().getField("createVisualBudgetUs");
        originalBank=bank.getBoolean(config);
        distant=config.getClass().getField("distantGeometry");
        originalDistant=distant.getBoolean(config);
        originalBudget=budget.getInt(config);
        if(!originalDistant || !config.getClass().getField("linearTicks").getBoolean(config)) throw new AssertionError("Wrong profile");
        for(String key:new String[]{"batchCreateTicks","distanceCreateTicks","throttleCreateVisuals","occludeFlywheel"})
            if(!config.getClass().getField(key).getBoolean(config)) throw new AssertionError(key);
        next();
    }

    static void verifySpace(boolean start) throws ReflectiveOperationException {
        var type=Class.forName("dev.slopium.visibility.ParticleSpace");
        type.getField("verify").setBoolean(null,start);
        if(start) return;
        long checked=type.getField("verified").getLong(null);
        LogUtils.getLogger().info("FACTORY particle motion compared {} empty paths against vanilla",checked);
        if(checked<1000) throw new AssertionError("Insufficient validated particle paths");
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
        budget.setInt(config,(mode&2)!=0 ? 250 : 0);
        distant.setBoolean(config,(mode&4)!=0);
        Class.forName("dev.slopium.client.Telemetry").getMethod("command",String.class).invoke(null,"mark");
        LogUtils.getLogger().info("FACTORY bank phase={} window={} mode={} eye={}",phase,group,mode,eye);
    }
    public void close() {
        try {
            bank.setBoolean(config,originalBank);
            budget.setInt(config,originalBudget);
            distant.setBoolean(config,originalDistant);
        } catch(ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }
}
