package dev.slopium.visibility;

import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltRenderer;
import com.simibubi.create.content.logistics.funnel.FunnelBlockEntity;
import com.simibubi.create.content.logistics.funnel.FunnelRenderer;
import com.simibubi.create.content.logistics.tunnel.BeltTunnelBlockEntity;
import com.simibubi.create.content.logistics.tunnel.BeltTunnelRenderer;
import com.simibubi.create.content.redstone.link.LinkBehaviour;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.FilteringBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.SidedFilteringBehaviour;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.BlockEntity;

/** With Flywheel only the inventory, filters and link overlays need the ordinary renderer. */
public final class BeltDraw {
    private BeltDraw() {}

    public static boolean empty(BlockEntity be) {
        if (!(be.getClass() == BeltBlockEntity.class || be instanceof BeltTunnelBlockEntity
                || be instanceof FunnelBlockEntity) || !ProcessedBlocks.allows(be)) return false;
        var smart = (SmartBlockEntity) be;
        var mc = Minecraft.getInstance();
        if (mc.level == null || smart.getLevel() != mc.level || smart.isVirtual()
                || SableGuard.protects(mc.level, be.getBlockPos()) || !VisualizationManager.supportsVisualization(mc.level))
            return false;
        var renderer = mc.getBlockEntityRenderDispatcher().getRenderer(be);
        if (renderer == null) return false;
        if (be instanceof BeltTunnelBlockEntity && renderer.getClass().equals(BeltTunnelRenderer.class)
                || be instanceof FunnelBlockEntity && renderer.getClass().equals(FunnelRenderer.class)) {
            if (smart.getBehaviour(LinkBehaviour.TYPE) != null) return false;
            for (var behaviour : smart.getAllBehaviours()) {
                if (!(behaviour instanceof FilteringBehaviour filter)) continue;
                var viewer = mc.getCameraEntity();
                if (viewer != null && viewer.level() == mc.level) {
                    float range = filter.getRenderDistance();
                    if (be.getBlockPos().distToCenterSqr(viewer.position()) > range * range) continue;
                }
                // Sided filters can hold a separate stack on each face.
                if (filter instanceof SidedFilteringBehaviour || !filter.getFilter().isEmpty()) return false;
            }
            return true;
        }
        if (!(be instanceof BeltBlockEntity belt) || !renderer.getClass().equals(BeltRenderer.class)) return false;
        if (!belt.isController() || belt.beltLength == 0) return true;
        var inventory = belt.getInventory();
        return inventory.getLazyClientItem() == null && inventory.getTransportedItems().isEmpty();
    }
}
