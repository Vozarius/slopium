// Nvidium terrain source port and adaptations, LGPL-3.0. See THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain;
import dev.slopium.client.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.*;
/** One lifetime per Sodium section manager. Unsupported paths never allocate NV resources. */
public final class TerrainBackend {
    private static volatile NvidiumWorldRenderer renderer;
    private record Retired(NvidiumWorldRenderer renderer,dev.slopium.terrain.gl.GlFence fence){}
    private static final java.util.ArrayDeque<Retired> retired=new java.util.ArrayDeque<>();
    public static void collect(){while(!retired.isEmpty()&&retired.peek().fence.signaled()){
        var item=retired.remove();try{item.renderer.delete();}finally{item.fence.free();}
    }}
    private static boolean failed,lastWanted;
    private static int lastPolicy;
    private static int policy(){var c=SlopiumConfig.get();return (c.enabled?1:0)|(c.nvidiumTerrain?2:0)|(c.visibleSections&&c.sectionsAnyBlock&&c.gpuGlassCulling?4:0);}
    public static volatile String unsupported;
    public static void unsupported(String why){unsupported=why;}
    public static boolean preferenceChanged(){return lastPolicy!=policy();}
    private static String reason="not initialized";
    public static volatile Vec3 camera=Vec3.ZERO;
    public static NvidiumWorldRenderer renderer(){return renderer;}
    public static boolean active(){return renderer!=null;}
    public static String status(){
        var current=renderer;
        if(current==null)return "Sodium: "+reason;
        if(!SlopiumConfig.get().diagnostics)return "Slopium NV terrain";
        return String.format(java.util.Locale.ROOT,"Slopium NV terrain | GPU opaque+visibility=%.3f ms | visibility=%.3f ms | translucent=%.3f ms",
            current.opaqueTimer.milliseconds(),current.getPipeline().visibilityTimer.milliseconds(),current.translucentTimer.milliseconds());
    }
    public static boolean prepare(){
        if(renderer!=null)return true;
        var c=GL.getCapabilities();
        var extensions=new java.util.HashSet<String>();
        for(int i=0;i<GL11C.glGetInteger(GL30C.GL_NUM_EXTENSIONS);i++)extensions.add(GL30C.glGetStringi(GL11C.GL_EXTENSIONS,i));
        lastPolicy=policy();
        lastWanted=SlopiumConfig.get().enabled&&SlopiumConfig.get().nvidiumTerrain;
        boolean modifiedFormat = net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkMeshFormats.COMPACT.getClass()
            != net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.impl.CompactChunkVertex.class;
        String incompatible=BackendChoice.incompatibleReason((policy()&4)!=0,Slopium.loaded("iris")||Slopium.loaded("oculus"),Slopium.loaded("veil")||modifiedFormat,Minecraft.getInstance().options.graphicsMode().get()==net.minecraft.client.GraphicsStatus.FABULOUS);
        var choice=BackendChoice.select(lastWanted&&!Boolean.getBoolean("slopium.forceSodium"),failed,
            BackendChoice.supports(c.OpenGL46,extensions),incompatible!=null);
        Nvidium.LOGGER.info("Terrain selection: {} missing={} compatibleGL46={}",choice,BackendChoice.REQUIRED.stream().filter(e->!extensions.contains(e)).toList(),c.OpenGL46);
        reason=incompatible!=null&&choice.equals("extended vertex/shader pipeline")?incompatible:choice;
        if(!choice.equals("NV"))return false;
        Nvidium.SUPPORTS_PERSISTENT_SPARSE_ADDRESSABLE_BUFFER=c.GL_ARB_sparse_buffer&&!System.getProperty("os.name").toLowerCase().contains("linux");
        unsupported=null;
        // Isolate pre-existing GL errors from failures created during our own setup.
        int priorError=GL11C.glGetError();
        if(priorError!=GL11C.GL_NO_ERROR)Nvidium.LOGGER.warn("Previous OpenGL error before NV initialization: {}",priorError);
        try(var init=new dev.slopium.terrain.gl.InitScope()){
            var candidate=new NvidiumWorldRenderer();
            int error=GL11C.glGetError();
            if(error!=GL11C.GL_NO_ERROR)throw new IllegalStateException("OpenGL error during NV initialization: "+error);
            init.commit();renderer=candidate;Nvidium.IS_ENABLED=true;Nvidium.LOGGER.info("Slopium source-ported NV terrain enabled");return true;
        }
        catch(RuntimeException|LinkageError ex){fail(ex);return false;}
    }
    public static void fail(Throwable error){failed=true;reason="backend failure (see log)";Nvidium.LOGGER.error("NV terrain failed; restoring Sodium",error);close();
        var mc=Minecraft.getInstance();mc.tell(()->{if(mc.level!=null)mc.levelRenderer.allChanged();});}
    public static void close(){
        Nvidium.IS_ENABLED=false;var old=renderer;renderer=null;
        // GPU addresses must remain resident until every submitted draw using them has completed.
        if(old!=null){old.retire();retired.add(new Retired(old,new dev.slopium.terrain.gl.GlFence()));}
        collect();
    }
}
