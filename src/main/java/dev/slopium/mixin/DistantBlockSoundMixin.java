package dev.slopium.mixin;

import com.mojang.blaze3d.audio.Listener;
import com.mojang.blaze3d.audio.ListenerTransform;
import dev.slopium.client.SlopiumConfig;
import dev.slopium.client.SlopiumStats;
import dev.slopium.visibility.SableGuard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundEngine.class)
public abstract class DistantBlockSoundMixin {
    @Shadow @Final private Listener listener;

    // After NeoForge resolves the sound and notifies listeners (including subtitles),
    // before allocating a scarce OpenAL source and waiting for the sound thread.
    @Inject(method = "play", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/sounds/SoundEngine;shouldLoopAutomatically(Lnet/minecraft/client/resources/sounds/SoundInstance;)Z"),
        cancellable = true)
    private void slopium$skipInaudibleBlock(SoundInstance sound, CallbackInfo ci) {
        var c = SlopiumConfig.get();
        if (!c.enabled || !c.cullDistantBlockSounds || sound.getClass() != SimpleSoundInstance.class
            || sound.getSource() != SoundSource.BLOCKS || sound.isRelative() || sound.isLooping()
            || sound.getAttenuation() != SoundInstance.Attenuation.LINEAR || sound.getSound().shouldStream()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || !mc.isSameThread() || listener.getTransform() == ListenerTransform.INITIAL) return;
        var ear = listener.getTransform().position();
        double radius = Math.max(1f, sound.getVolume()) * sound.getSound().getAttenuationDistance() + 4;
        if (!(radius > 4 && ear.distanceToSqr(sound.getX(), sound.getY(), sound.getZ()) > radius * radius)) return;
        if (SableGuard.protects(mc.level, BlockPos.containing(sound.getX(), sound.getY(), sound.getZ()))
            || SableGuard.protects(mc.level, BlockPos.containing(ear))) return;
        if (c.diagnostics) SlopiumStats.distantBlockSoundsSkipped++;
        ci.cancel();
    }
}
