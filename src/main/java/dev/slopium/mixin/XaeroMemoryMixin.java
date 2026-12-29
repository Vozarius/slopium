package dev.slopium.mixin;

import dev.slopium.client.SlopiumConfig;
import dev.slopium.client.Telemetry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

@Mixin(targets="xaero.map.MapLimiter", remap=false)
public abstract class XaeroMemoryMixin {
    @Unique private long slopium$checked;
    @Unique private int slopium$free;

    @WrapOperation(method="updateAvailableVRAM", require=0,
        at=@At(value="INVOKE", target="Lorg/lwjgl/opengl/GL11;glGetIntegerv(ILjava/nio/IntBuffer;)V"))
    private void slopium$sample(int id, java.nio.IntBuffer result, Operation<Void> original) {
        var c = SlopiumConfig.get();
        if (id != 36937 || !c.enabled || !c.budgetXaeroWriter) {
            slopium$checked=0;
            original.call(id,result);
            return;
        }
        long start = Telemetry.renderTimer();
        long now = System.nanoTime();
        boolean reuse = slopium$checked != 0 && now - slopium$checked < 100_000_000L && slopium$free >= 1048576;
        if (reuse) result.put(result.position(),slopium$free);
        else {
            original.call(id,result);
            slopium$free=result.get(result.position());
            slopium$checked=now;
        }
        if (start != 0) Telemetry.vramQuery(start,reuse);
    }
}
