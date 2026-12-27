// Nvidium terrain source port and adaptations, LGPL-3.0. See THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain.gl;
import static org.lwjgl.opengl.GL45C.*;
import com.mojang.blaze3d.platform.GlStateManager;
/** Restore shared GL state for vanilla, Create, particles and other renderers. */
public final class TerrainState implements AutoCloseable {
    private final int program=glGetInteger(GL_CURRENT_PROGRAM),vao=glGetInteger(GL_VERTEX_ARRAY_BINDING),active=glGetInteger(GL_ACTIVE_TEXTURE);
    private final int depthFunc=glGetInteger(GL_DEPTH_FUNC);
    private final boolean depth=glIsEnabled(GL_DEPTH_TEST),blend=glIsEnabled(GL_BLEND),cull=glIsEnabled(GL_CULL_FACE),depthWrite=glGetBoolean(GL_DEPTH_WRITEMASK);
    private final int srcRgb=glGetInteger(GL_BLEND_SRC_RGB),dstRgb=glGetInteger(GL_BLEND_DST_RGB),srcAlpha=glGetInteger(GL_BLEND_SRC_ALPHA),dstAlpha=glGetInteger(GL_BLEND_DST_ALPHA);
    private final int[] samplers={glGetIntegeri(GL_SAMPLER_BINDING,0),glGetIntegeri(GL_SAMPLER_BINDING,1)};
    private final int[] textures=new int[2];
    private final java.nio.ByteBuffer mask=org.lwjgl.BufferUtils.createByteBuffer(4);
    public TerrainState(){glGetBooleanv(GL_COLOR_WRITEMASK,mask);for(int i=0;i<2;i++){GlStateManager._activeTexture(GL_TEXTURE0+i);textures[i]=glGetInteger(GL_TEXTURE_BINDING_2D);}GlStateManager._activeTexture(active);}
    private static void enabled(int cap,boolean value){if(value)glEnable(cap);else glDisable(cap);}
    public void close(){
        glUseProgram(program);glBindVertexArray(vao);enabled(GL_DEPTH_TEST,depth);enabled(GL_BLEND,blend);enabled(GL_CULL_FACE,cull);
        glDepthFunc(depthFunc);glDepthMask(depthWrite);glBlendFuncSeparate(srcRgb,dstRgb,srcAlpha,dstAlpha);
        glColorMask(mask.get(0)!=0,mask.get(1)!=0,mask.get(2)!=0,mask.get(3)!=0);
        if(depth)GlStateManager._enableDepthTest();else GlStateManager._disableDepthTest();
        if(blend)GlStateManager._enableBlend();else GlStateManager._disableBlend();
        if(cull)GlStateManager._enableCull();else GlStateManager._disableCull();
        GlStateManager._depthFunc(depthFunc);GlStateManager._depthMask(depthWrite);GlStateManager._blendFuncSeparate(srcRgb,dstRgb,srcAlpha,dstAlpha);
        GlStateManager._colorMask(mask.get(0)!=0,mask.get(1)!=0,mask.get(2)!=0,mask.get(3)!=0);
        for(int i=0;i<2;i++){glBindSampler(i,samplers[i]);GlStateManager._activeTexture(GL_TEXTURE0+i);GlStateManager._bindTexture(textures[i]);}GlStateManager._activeTexture(active);
    }
}
