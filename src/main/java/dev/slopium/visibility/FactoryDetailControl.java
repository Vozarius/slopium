package dev.slopium.visibility;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlockEntity;
import net.minecraft.client.Minecraft;

/** Visual detail cutoff only. World data, panel behaviour ticks and item stacks are untouched. */
public final class FactoryDetailControl {
    public static final int DETAIL = 3;
    private FactoryDetailControl() {}
    public static boolean far(FactoryPanelBlockEntity panel, int distance) {
        if (!eligible(panel)) return false;
        var mc = Minecraft.getInstance();
        var pos = panel.getBlockPos();
        double radius = RenderBudget.radius(distance);
        return pos.distToCenterSqr(mc.gameRenderer.getMainCamera().getPosition()) > radius*radius;
    }

    static boolean eligible(FactoryPanelBlockEntity panel) {
        if (!eligibleLine(panel)) return false;
        var mc = Minecraft.getInstance();
        return !(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && hit.getBlockPos().equals(panel.getBlockPos()));
    }

    public static boolean eligibleLine(FactoryPanelBlockEntity panel) {
        if(!ProcessedBlocks.allows(panel))return false;
        var mc = Minecraft.getInstance(); var level = panel.getLevel(); var pos = panel.getBlockPos();
        if (level == null || !level.isClientSide || level != mc.level || panel.isVirtual()
                || SableGuard.protects(level,pos)) return false;
        return true;
    }
}
