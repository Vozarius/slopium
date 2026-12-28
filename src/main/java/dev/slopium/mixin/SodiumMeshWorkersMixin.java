package dev.slopium.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.slopium.client.SlopiumConfig;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.executor.ChunkBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Only client mesh compilation for already loaded terrain. Respect explicit Sodium choices. */
@Mixin(value = ChunkBuilder.class, remap = false)
public abstract class SodiumMeshWorkersMixin {
    @ModifyExpressionValue(method = "getThreadCount", at = @At(value = "INVOKE",
        target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/executor/ChunkBuilder;getOptimalThreadCount()I"))
    private static int slopium$automaticWorkers(int workers) {
        var c = SlopiumConfig.get();
        return c.enabled && c.limitMeshWorkers ? Math.min(workers, 2) : workers;
    }
}
