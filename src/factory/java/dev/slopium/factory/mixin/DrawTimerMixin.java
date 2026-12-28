package dev.slopium.factory.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.slopium.factory.FactoryBenchmark;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Diagnostic JVM only. Pair the original returns of Sodium's non-recursive dispatcher. */
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer", remap = false, priority = 900)
public abstract class DrawTimerMixin {
    @Inject(method = "renderBlockEntity", at = @At("HEAD"))
    private static void factory$before(CallbackInfo ci) {
        FactoryBenchmark.beginDraw();
    }

    @Inject(method = "renderBlockEntity", at = @At("RETURN"))
    private static void factory$after(CallbackInfo ci, @Local(argsOnly = true) BlockEntity be) {
        FactoryBenchmark.endDraw(be.getClass());
    }
}
