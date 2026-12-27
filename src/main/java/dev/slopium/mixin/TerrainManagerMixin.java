package dev.slopium.mixin;
import dev.slopium.terrain.*;
import dev.slopium.terrain.sodiumCompat.NvidiumCompactChunkVertex;
import net.caffeinemc.mods.sodium.client.render.chunk.*;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexType;
import net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.SortBehavior;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.*;
import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(value=RenderSectionManager.class,remap=false)
public abstract class TerrainManagerMixin {
    @Unique private Viewport slopium$viewport;
    @Unique private int slopium$glCheckCountdown;
    @ModifyVariable(method="<init>",at=@At("HEAD"),argsOnly=true)
    private static SortBehavior slopium$sort(SortBehavior original){return TerrainBackend.prepare()?SortBehavior.OFF:original;}
    @ModifyArg(method="<init>",at=@At(value="INVOKE",target="Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/executor/ChunkBuilder;<init>(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexType;)V"),index=1)
    private ChunkVertexType slopium$format(ChunkVertexType original){
        if (!TerrainBackend.active()) return original;
        if (original.getClass() != net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.impl.CompactChunkVertex.class) {
            TerrainBackend.fail(new IllegalStateException("Another renderer replaced Sodium's terrain vertex format"));
            return original;
        }
        return NvidiumCompactChunkVertex.INSTANCE;
    }
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method="createTerrainRenderList",at=@At(value="INVOKE",target="Lnet/caffeinemc/mods/sodium/client/render/chunk/translucent_sorting/SortBehavior;getDeferMode()Lnet/caffeinemc/mods/sodium/client/render/chunk/DeferMode;"))
    private DeferMode slopium$noCpuSort(SortBehavior behavior,com.llamalad7.mixinextras.injector.wrapoperation.Operation<DeferMode> original){return behavior==SortBehavior.OFF?DeferMode.ZERO_FRAMES:original.call(behavior);}
    @Inject(method="update",at=@At("HEAD"))
    private void slopium$view(Camera camera,Viewport viewport,boolean spectator,CallbackInfo ci){slopium$viewport=viewport;TerrainBackend.camera=camera.getPosition();}
    @Inject(method="shouldUseOcclusionCulling",at=@At("HEAD"),cancellable=true)
    private void slopium$gpuOwnsOcclusion(CallbackInfoReturnable<Boolean> cir){if(TerrainBackend.active())cir.setReturnValue(false);}
    @Inject(method="renderLayer",at=@At("HEAD"),cancellable=true)
    private void slopium$draw(ChunkRenderMatrices matrices,TerrainRenderPass pass,double x,double y,double z,CallbackInfo ci){
        if(!TerrainBackend.active())return;
        ci.cancel();
        try{
            int fbo=org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
            var target=net.minecraft.client.Minecraft.getInstance().getMainRenderTarget();
            if(fbo!=target.frameBufferId||org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL13C.GL_SAMPLES)>0)
                throw new IllegalStateException("Custom framebuffer/MSAA requires Sodium");
            try(var stack=org.lwjgl.system.MemoryStack.stackPush()){
                var viewport=stack.mallocInt(4);
                org.lwjgl.opengl.GL11C.glGetIntegerv(org.lwjgl.opengl.GL11C.GL_VIEWPORT,viewport);
                if(viewport.get(0)!=0||viewport.get(1)!=0||viewport.get(2)!=target.width||viewport.get(3)!=target.height)
                    throw new IllegalStateException("Custom terrain viewport requires Sodium");
            }
            pass.startDrawing();
            try(var saved=new dev.slopium.terrain.gl.TerrainState()){if(pass==DefaultTerrainRenderPasses.SOLID)TerrainBackend.renderer().renderFrame(slopium$viewport,matrices,x,y,z);
                else if(pass==DefaultTerrainRenderPasses.TRANSLUCENT)TerrainBackend.renderer().renderTranslucent();}
            finally{pass.endDrawing();}
            if(pass==DefaultTerrainRenderPasses.SOLID&&slopium$glCheckCountdown--<=0){
                slopium$glCheckCountdown=63;
                int error=org.lwjgl.opengl.GL11C.glGetError();
                if(error!=org.lwjgl.opengl.GL11C.GL_NO_ERROR)throw new IllegalStateException("OpenGL error in NV terrain: "+error);
            }
        }catch(RuntimeException|LinkageError ex){
            // A failed pass can exit before the renderer's normal state cleanup.
            // Do not leave NV unified-addressing enabled for Sodium's next frame.
            try {
                org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.NVRepresentativeFragmentTest.GL_REPRESENTATIVE_FRAGMENT_TEST_NV);
                org.lwjgl.opengl.GL11.glDisableClientState(org.lwjgl.opengl.NVUniformBufferUnifiedMemory.GL_UNIFORM_BUFFER_UNIFIED_NV);
                org.lwjgl.opengl.GL11.glDisableClientState(org.lwjgl.opengl.NVVertexBufferUnifiedMemory.GL_VERTEX_ATTRIB_ARRAY_UNIFIED_NV);
                org.lwjgl.opengl.GL11.glDisableClientState(org.lwjgl.opengl.NVVertexBufferUnifiedMemory.GL_ELEMENT_ARRAY_UNIFIED_NV);
                org.lwjgl.opengl.GL11.glDisableClientState(dev.slopium.terrain.RenderPipeline.GL_DRAW_INDIRECT_UNIFIED_NV);
            } catch(RuntimeException|LinkageError cleanup){ex.addSuppressed(cleanup);}
            TerrainBackend.fail(ex);
        }
    }
    @Inject(method="destroy",at=@At("HEAD"))
    private void slopium$destroy(CallbackInfo ci){TerrainBackend.close();}
}
