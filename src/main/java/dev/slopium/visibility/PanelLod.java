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
    public static final ThreadLocal<PanelPrefixes> PREFIXES = ThreadLocal.withInitial(PanelPrefixes::new);

    public static final ThreadLocal<PanelPrefixes> NATIVE = ThreadLocal.withInitial(PanelPrefixes::new);

    private static void orient(PoseStack pose, BlockState state) {
        pose.pushPose();
        pose.translate(.5,.5,.5);
        pose.mulPose(Axis.YP.rotation(FactoryPanelBlock.getYRot(state)));
        pose.mulPose(Axis.XP.rotation(FactoryPanelBlock.getXRot(state)+Mth.HALF_PI));
        pose.mulPose(Axis.YP.rotation(Mth.PI));
        pose.translate(-.5,-.5,-.5);
    }

    public static boolean icons(FactoryPanelBlockEntity board, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!FactoryDetailControl.far(board,FactoryDetailControl.DETAIL)) return false;
        var mc = Minecraft.getInstance();
        // A 3D filter should not force native rendering of the other three slots.
        TextureAtlasSprite tl = null, tr = null, bl = null, br = null;
        for (var panel : board.panels.values()) {
            if (!panel.isActive()) continue;
            var stack = panel.getFilter();
            if (stack.isEmpty()) continue;
            TextureAtlasSprite sprite = null;
            if (!stack.hasFoil() && !(stack.getItem() instanceof net.minecraft.world.item.BlockItem)) {
                var model = mc.getItemRenderer().getModel(stack,board.getLevel(),null,0);
                if (!model.isGui3d() && !model.isCustomRenderer()) sprite = model.getParticleIcon();
            }
            if (sprite == null || sprite.contents().name().equals(
                    net.minecraft.client.renderer.texture.MissingTextureAtlasSprite.getLocation())) {
                var transform = panel.getSlotPositioning();
                var level = board.getLevel();
                var pos = board.getBlockPos();
                var state = board.getBlockState();
                if (!transform.shouldRender(level,pos,state)) continue;
                pose.pushPose();
                try {
                    transform.transform(level,pos,state,pose);
                    com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxRenderer
                        .renderItemIntoValueBox(stack,pose,buffers,light,overlay);
                } finally { pose.popPose(); }
                continue;
            }
            switch (panel.slot) {
                case TOP_LEFT -> tl = sprite;
                case TOP_RIGHT -> tr = sprite;
                case BOTTOM_LEFT -> bl = sprite;
                case BOTTOM_RIGHT -> br = sprite;
            }
        }
        if (tl == null && tr == null && bl == null && br == null) return true;
        orient(pose,board.getBlockState());
        try {
            var out = buffers.getBuffer(RenderType.cutoutMipped());
            icon(out, pose.last(), tl, .75f, .75f, light);
            icon(out, pose.last(), tr, .25f, .75f, light);
            icon(out, pose.last(), bl, .75f, .25f, light);
            icon(out, pose.last(), br, .25f, .25f, light);
        } finally { pose.popPose(); }
        return true;
    }

    private static void icon(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite sprite,
                             float x, float z, int light) {
        if (sprite == null) return;
        quad(out,pose,sprite,x-.128f,z-.128f,x+.128f,z+.128f,.155f,-1,light);
        Telemetry.panelIcon();
    }

    public static boolean line(FactoryPanelBehaviour panel, FactoryPanelConnection link, PoseStack pose,
                               MultiBufferSource buffers, int light) {
        if (!(panel.blockEntity instanceof FactoryPanelBlockEntity board)
                || panel.targetedByLinks.containsKey(link.from.pos())) return false;
        var mc = Minecraft.getInstance();
        var state=board.getBlockState();
        var path=link.getPath(panel.getWorld(),state,panel.getPanelPosition());
        if (path.isEmpty()) return true;
        Direction first = path.getFirst();
        int straight = 1;
        while (straight < path.size() && path.get(straight) == first) straight++;
        int covered = PREFIXES.get().covered(board.getBlockPos().asLong(), panel.slot.ordinal(), first.ordinal(), straight);
        if (covered == path.size()) {
            Telemetry.panelRuns(path.size(),0);
            return true;
        }
        var sprite=mc.getBlockRenderer().getBlockModel(Blocks.WHITE_CONCRETE.defaultBlockState()).getParticleIcon();
        int status = panel.getIngredientStatusColor();
        int color = 0xff000000 | status;
        // Put overlapping status colours on distinct planes. Unmet demand wins.
        float depth = .002f + .001f * switch (status) {
            case 0x888898 -> 0;
            case 0x9EFF7F -> 1;
            case 0x22AFAF -> 2;
            case 0x5B3B3B -> 3;
            default -> 4;
        };
        float x=.25f+.5f*panel.slot.xOffset, z=.25f+.5f*panel.slot.yOffset;
        x += first.getStepX() * covered * .5f;
        z += first.getStepZ() * covered * .5f;
        orient(pose,state);
        try {
            var out=buffers.getBuffer(RenderType.cutoutMipped());
            int runs=0;
            for (int i=covered;i<path.size();) {
                Direction dir=path.get(i);
                int end=i < straight ? straight : i+1;
                while (end<path.size() && path.get(end)==dir) end++;
                float x1=x+dir.getStepX()*(end-i)*.5f, z1=z+dir.getStepZ()*(end-i)*.5f;
                quad(out,pose.last(),sprite,Math.min(x,x1)-.022f,Math.min(z,z1)-.022f,
                    Math.max(x,x1)+.022f,Math.max(z,z1)+.022f,depth+(dir.getStepX()==0?.0005f:0),color,net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
                x=x1; z=z1; i=end; runs++;
            }
            Telemetry.panelRuns(path.size(),runs);
        } finally { pose.popPose(); }
        return true;
    }

    private static void quad(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite sprite,
                             float x0,float z0,float x1,float z1,float y,int color,int light) {
        // The same route may be drawn by hundreds of sources. A shared
        // texel prevents coplanar runs sampling different parts of the atlas.
        if (color != -1) {
            float u = (sprite.getU0()+sprite.getU1())*.5f, v = (sprite.getV0()+sprite.getV1())*.5f;
            vertex(out,pose,x0,y,z0,u,v,color,light);
            vertex(out,pose,x0,y,z1,u,v,color,light);
            vertex(out,pose,x1,y,z1,u,v,color,light);
            vertex(out,pose,x1,y,z0,u,v,color,light);
            return;
        }
        vertex(out,pose,x0,y,z0,sprite.getU1(),sprite.getV1(),color,light);
        vertex(out,pose,x0,y,z1,sprite.getU1(),sprite.getV0(),color,light);
        vertex(out,pose,x1,y,z1,sprite.getU0(),sprite.getV0(),color,light);
        vertex(out,pose,x1,y,z0,sprite.getU0(),sprite.getV1(),color,light);
    }

    private static void vertex(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,float u,float v,int color,int light) {
        out.addVertex(pose,x,y,z).setColor(color).setUv(u,v).setLight(light).setNormal(pose,0,1,0);
    }
}
