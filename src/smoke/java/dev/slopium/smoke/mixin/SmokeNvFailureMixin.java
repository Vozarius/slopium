package dev.slopium.smoke.mixin;

import dev.slopium.smoke.SmokeFailure;
import dev.slopium.terrain.NvidiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=NvidiumWorldRenderer.class,remap=false)
public abstract class SmokeNvFailureMixin {
    @Inject(method="renderFrame",at=@At("HEAD"))
    private void slopium$injectFailure(Viewport view,ChunkRenderMatrices matrices,double x,double y,double z,CallbackInfo ci){
        if(!SmokeFailure.failNextNvDraw)return;
        SmokeFailure.failNextNvDraw=false;
        // Leave the same states a failed NV pass could leave behind.
        org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.NVRepresentativeFragmentTest.GL_REPRESENTATIVE_FRAGMENT_TEST_NV);
        org.lwjgl.opengl.GL11.glEnableClientState(org.lwjgl.opengl.NVUniformBufferUnifiedMemory.GL_UNIFORM_BUFFER_UNIFIED_NV);
        org.lwjgl.opengl.GL11.glEnableClientState(org.lwjgl.opengl.NVVertexBufferUnifiedMemory.GL_VERTEX_ATTRIB_ARRAY_UNIFIED_NV);
        org.lwjgl.opengl.GL11.glEnableClientState(org.lwjgl.opengl.NVVertexBufferUnifiedMemory.GL_ELEMENT_ARRAY_UNIFIED_NV);
        org.lwjgl.opengl.GL11.glEnableClientState(dev.slopium.terrain.RenderPipeline.GL_DRAW_INDIRECT_UNIFIED_NV);
        throw new IllegalStateException("Intentional NV draw failure from smoke test");
    }
}
