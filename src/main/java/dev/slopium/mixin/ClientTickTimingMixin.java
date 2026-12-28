package dev.slopium.mixin;

import dev.slopium.client.Telemetry;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class ClientTickTimingMixin {
    @Inject(method="tickEntities", at=@At("HEAD"))
    private void slopium$start(CallbackInfo ci) { Telemetry.tickPhase(0); }
    @Inject(method="tickEntities", at=@At(value="INVOKE",
        target="Lnet/minecraft/client/multiplayer/ClientLevel;tickBlockEntities()V"))
    private void slopium$blocks(CallbackInfo ci) {
        Telemetry.tickPhase(1);
        if (dev.slopium.client.Slopium.createAvailable())
            dev.slopium.visibility.CreateDistanceControl.begin((ClientLevel)(Object)this);
    }
    @Inject(method="tickEntities", at=@At("RETURN"))
    private void slopium$end(CallbackInfo ci) {
        if (dev.slopium.client.Slopium.createAvailable()) dev.slopium.visibility.CreateDistanceControl.end();
        Telemetry.tickPhase(2);
    }
}
