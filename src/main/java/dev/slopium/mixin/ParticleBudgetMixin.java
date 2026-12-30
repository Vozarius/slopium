package dev.slopium.mixin;

import dev.slopium.client.SlopiumConfig;
import dev.slopium.client.SlopiumStats;
import dev.slopium.visibility.EmissionBudget;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import dev.slopium.visibility.SableGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleEngine.class)
public abstract class ParticleBudgetMixin {
    @Unique private final EmissionBudget slopium$emissions = new EmissionBudget();
    @Inject(method = "tick", at = @At("HEAD"))
    private void slopium$nextBudget(CallbackInfo ci) {
        dev.slopium.client.Telemetry.tickPhase(3);
        slopium$emissions.nextTick();
        dev.slopium.visibility.ParticleSpace.begin();
    }
    @Inject(method = "tick", at = @At("RETURN"))
    private void slopium$endParticles(CallbackInfo ci) {
        dev.slopium.visibility.ParticleSpace.end();
        dev.slopium.client.Telemetry.tickPhase(4);
    }
    @Inject(method = "clearParticles", at = @At("HEAD"))
    private void slopium$resetBudget(CallbackInfo ci) { slopium$emissions.reset(); }
    // Let NeoForge's addDestroyEffects run. Once the standard admission budget is
    // exhausted, avoid creating up to 64 discarded TerrainParticles per broken cube.
    @Inject(method = "destroy", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/state/BlockState;getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;"),
        cancellable = true)
    private void slopium$skipDebrisBatch(BlockPos pos, BlockState state, CallbackInfo ci) {
        var c = SlopiumConfig.get();
        if (c.enabled && (c.disableParticles || c.particleBudget && (slopium$emissions.full(c.particlesPerTick)
                || slopium$emissions.reserveForNearby(c.particlesPerTick) && slopium$far(pos)))) {
            if (c.diagnostics) SlopiumStats.debrisBatchesSkipped++;
            ci.cancel();
        }
    }
    @Unique private static boolean slopium$far(BlockPos pos) {
        var client = net.minecraft.client.Minecraft.getInstance();
        if (client.level == null || !client.isSameThread()) return false;
        var camera = client.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) return false;
        var eye = camera.getPosition();
        return pos.distToCenterSqr(eye) > 32*32 && !SableGuard.protects(client.level,pos)
            && !SableGuard.protects(client.level,BlockPos.containing(eye));
    }
    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void slopium$limitEmission(Particle particle, CallbackInfo ci) {
        var c = SlopiumConfig.get();
        if (!c.enabled || !c.particleBudget || c.disableParticles) { slopium$emissions.reset(); return; }
        boolean distant = particle instanceof TerrainParticle && slopium$emissions.reserveForNearby(c.particlesPerTick)
            && !slopium$emissions.full(c.particlesPerTick)
            && slopium$far(BlockPos.containing(((dev.slopium.visibility.ParticlePosition)particle).slopium$renderPosition(1)));
        if (distant || !slopium$emissions.allow(c.particlesPerTick)) {
            if (c.diagnostics) SlopiumStats.particleBudgetSkipped++;
            ci.cancel();
        }
    }
}
