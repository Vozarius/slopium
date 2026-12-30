package dev.slopium.visibility;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dev.slopium.client.SlopiumConfig;
import dev.slopium.client.SlopiumStats;
import dev.slopium.compat.EntityVisibility;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class CreateTickControl {
    private CreateTickControl() {}

    /** Evaluated once per ticker binding, never for each tick. */
    public static boolean isCandidate(BlockEntity be) {
        return be instanceof SmartBlockEntity
            && be instanceof CreateState && be instanceof TrackedBlockEntity;
    }

    /** Caller has already cached isCandidate for this final block-entity reference. */
    public static boolean skipEligible(BlockEntity be, SlopiumConfig config) {
        if(!ProcessedBlocks.allows(be))return false;
        var level = be.getLevel();
        if (level == null || !level.isClientSide) return false;
        var client = Minecraft.getInstance();
        var smart = (SmartBlockEntity) be;
        var tracked = (TrackedBlockEntity) be;
        if (config.diagnostics) SlopiumStats.eligibleTicksChecked++;
        if (level != client.level || client.player == null || client.isPaused()
                || smart.isVirtual() || CreateDistanceControl.cargo(be) || !((CreateState) be).slopium$initialized()) {
            tracked.slopium$resetHiddenState();
            if (config.diagnostics) SlopiumStats.tickNotReady++;
            return false;
        }
        if (!EntityVisibility.hidden(be, be.getType())) {
            tracked.slopium$resetHiddenState();
            if (config.diagnostics) SlopiumStats.tickVisibleOrExcluded++;
            return false;
        }
        var pos = be.getBlockPos();
        var camera = client.gameRenderer.getMainCamera();
        double distance = camera.getPosition().distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        if (distance <= (double) config.protectedDistance * config.protectedDistance) {
            tracked.slopium$resetHiddenState();
            if (config.diagnostics) SlopiumStats.tickNear++;
            return false;
        }
        if (SableGuard.protects(level, pos)) {
            tracked.slopium$resetHiddenState();
            if (config.diagnostics) SlopiumStats.tickSableProtected++;
            return false;
        }
        if (config.diagnostics) SlopiumStats.hiddenTicksChecked++;
        boolean skip = tracked.slopium$tickGate().skip(level.getGameTime(), true,
            config.hiddenGraceTicks, config.hiddenTickInterval, pos.hashCode());
        if (skip && config.diagnostics) SlopiumStats.hiddenTicksSkipped++;
        return skip;
    }
}

