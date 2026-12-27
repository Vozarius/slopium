package dev.slopium.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(net.minecraft.client.Minecraft.class)
public abstract class TerrainFrameMixin {
    // Also poll in menus after a world was closed; never wait for the GPU.
    @Inject(method="runTick",at=@At("TAIL"))
    private void slopium$streams(boolean render,CallbackInfo ci){dev.slopium.terrain.TerrainBackend.collect();}
}
