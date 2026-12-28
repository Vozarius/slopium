package dev.slopium.visibility;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.content.logistics.factoryBoard.*;
import dev.slopium.client.Telemetry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Work in the board's local XZ plane, sharing the existing cutout atlas batch. */
public final class PanelLod {
    private PanelLod() {}

    private static void orient(PoseStack pose, BlockState state) {
        pose.pushPose();
        pose.translate(.5,.5,.5);
        pose.mulPose(Axis.YP.rotation(FactoryPanelBlock.getYRot(state)));
        pose.mulPose(Axis.XP.rotation(FactoryPanelBlock.getXRot(state)+Mth.HALF_PI));
        pose.mulPose(Axis.YP.rotation(Mth.PI));
        pose.translate(-.5,-.5,-.5);
    }

    public static boolean icons(FactoryPanelBlockEntity board, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!FactoryDetailControl.far(board,2)) return false;
        var mc = Minecraft.getInstance();
        orient(pose,board.getBlockState());
        try {
            var out = buffers.getBuffer(RenderType.cutoutMipped());
            for (var panel : board.panels.values()) {
                if (!panel.isActive()) continue;
                var stack = panel.getFilter();
                if (stack.isEmpty()) continue;
                var sprite = mc.getItemRenderer().getModel(stack,board.getLevel(),null,0).getParticleIcon();
                float x=.25f+.5f*panel.slot.xOffset, z=.25f+.5f*panel.slot.yOffset;
                quad(out,pose.last(),sprite,x-.15f,z-.15f,x+.15f,z+.15f,.155f,-1,light);
                Telemetry.panelIcon();
            }
        } finally { pose.popPose(); }
        return true;
    }

    public static boolean line(FactoryPanelBehaviour panel, FactoryPanelConnection link, PoseStack pose,
                               MultiBufferSource buffers, int light) {
        if (!(panel.blockEntity instanceof FactoryPanelBlockEntity board)
                || panel.targetedByLinks.containsKey(link.from.pos()) || !FactoryDetailControl.far(board,2)) return false;
        var mc = Minecraft.getInstance();
        if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getBlockPos().equals(link.from.pos())) return false;
        var state=board.getBlockState();
        var path=link.getPath(panel.getWorld(),state,panel.getPanelPosition());
        if (path.isEmpty()) return true;
        var sprite=mc.getBlockRenderer().getBlockModel(Blocks.WHITE_CONCRETE.defaultBlockState()).getParticleIcon();
        int color=0xff000000 | panel.getIngredientStatusColor();
        float x=.25f+.5f*panel.slot.xOffset, z=.25f+.5f*panel.slot.yOffset;
        orient(pose,state);
        try {
            var out=buffers.getBuffer(RenderType.cutoutMipped());
            int runs=0;
            for (int i=0;i<path.size();) {
                Direction dir=path.get(i);
                int end=i+1;
                while (end<path.size() && path.get(end)==dir) end++;
                float x1=x+dir.getStepX()*(end-i)*.5f, z1=z+dir.getStepZ()*(end-i)*.5f;
                quad(out,pose.last(),sprite,Math.min(x,x1)-.022f,Math.min(z,z1)-.022f,
                    Math.max(x,x1)+.022f,Math.max(z,z1)+.022f,.012f+(dir.getStepX()==0?.001f:0),color,light);
                x=x1; z=z1; i=end; runs++;
            }
            Telemetry.panelRuns(path.size(),runs);
        } finally { pose.popPose(); }
        return true;
    }

    private static void quad(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite sprite,
                             float x0,float z0,float x1,float z1,float y,int color,int light) {
        vertex(out,pose,x0,y,z0,sprite.getU1(),sprite.getV1(),color,light);
        vertex(out,pose,x0,y,z1,sprite.getU1(),sprite.getV0(),color,light);
        vertex(out,pose,x1,y,z1,sprite.getU0(),sprite.getV0(),color,light);
        vertex(out,pose,x1,y,z0,sprite.getU0(),sprite.getV1(),color,light);
    }

    private static void vertex(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,float u,float v,int color,int light) {
        out.addVertex(pose,x,y,z).setColor(color).setUv(u,v).setLight(light).setNormal(pose,0,1,0);
    }
}
