package dev.slopium.mixin;

import dev.slopium.client.SlopiumConfig;
import dev.slopium.client.Telemetry;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="xaero.map.MapWriter", remap=false)
public abstract class XaeroWriterMixin {
    // In this Xaero version the scan duration is area*1000/rate. Keep its cursor,
    // elapsed-time accounting, locks, loading, saving and upload scheduling intact.
    @ModifyConstant(method="onRender", constant=@Constant(intValue=1500), require=0, allow=1)
    private int slopium$scanRate(int rate) {
        var c = SlopiumConfig.get();
        if (!c.enabled || !c.budgetXaeroWriter) return rate;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.screen != null || mc.player == null || mc.isPaused()) return rate;
        Telemetry.writerBudgeted();
        return 600;
    }

    @Inject(method="onRender", at=@At("HEAD"), require=0)
    private void slopium$start(CallbackInfo ci) { Telemetry.writer(true); }
    @Inject(method="onRender", at=@At("RETURN"), require=0)
    private void slopium$end(CallbackInfo ci) { Telemetry.writer(false); }
}
