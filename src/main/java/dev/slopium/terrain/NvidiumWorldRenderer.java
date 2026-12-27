// Nvidium terrain source port and adaptations, LGPL-3.0. See THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain;
import dev.slopium.terrain.gl.RenderDevice;
import dev.slopium.terrain.managers.SectionManager;
import dev.slopium.terrain.util.*;
import net.caffeinemc.mods.sodium.client.render.chunk.*;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import java.util.ArrayList;
/** Source port of Nvidium's terrain orchestration. Sodium owns build scheduling and BE candidates. */
public final class NvidiumWorldRenderer {
    private final RenderDevice device=new RenderDevice();
    private final UploadingBufferStream uploadStream=new UploadingBufferStream(device,32_000_000);
    private final DownloadTaskStream downloadStream=Nvidium.config.statistics_level==dev.slopium.terrain.config.StatisticsLoggingLevel.NONE?null:new DownloadTaskStream(device,4,8_000_000);
    private final SectionManager sections=new SectionManager(device,512L<<20,uploadStream,16,this);
    private final RenderPipeline pipeline=new RenderPipeline(device,uploadStream,downloadStream,sections);
    public final dev.slopium.framegen.GpuTimer opaqueTimer=dev.slopium.terrain.gl.InitScope.timer(),translucentTimer=dev.slopium.terrain.gl.InitScope.timer();
    public void renderFrame(Viewport view,ChunkRenderMatrices matrices,double x,double y,double z){boolean timing=dev.slopium.client.SlopiumConfig.get().diagnostics;if(timing)opaqueTimer.start();try{pipeline.renderFrame(view,matrices,x,y,z);}finally{if(timing)opaqueTimer.stop();}}

    public void renderTranslucent(){boolean timing=dev.slopium.client.SlopiumConfig.get().diagnostics;if(timing)translucentTimer.start();try{pipeline.renderTranslucent();}finally{if(timing)translucentTimer.stop();}}
    public void uploadBuildResult(ChunkBuildOutput result){sections.uploadChunkBuildResult(result);}
    public void deleteSection(RenderSection section){sections.deleteSection(section);}
    public void enqueueRegionSort(int id){pipeline.enqueueRegionSort(id);}
    public SectionManager getSectionManager(){return sections;}
    public RenderPipeline getPipeline(){return pipeline;}
    public long getMaxGeometryMemory(){return 512;}
    public void setTransformation(int id,org.joml.Matrix4fc transform){pipeline.setTransformation(id,transform);}
    public void setOrigin(int id,int x,int y,int z){pipeline.setOrigin(id,x,y,z);}
    public void reloadShaders(){pipeline.reloadShaders();}
    public void addDebugInfo(ArrayList<String> lines){lines.add("Slopium NV terrain (Nvidium port): "+sections.terrainAreana.getUsedMB()+" MiB");pipeline.addDebugInfo(lines);}
    // A retired renderer must not enqueue more GPU work after its retirement fence.
    public void retire(){TickableManager.remove(uploadStream);if(downloadStream!=null)TickableManager.remove(downloadStream);}
    public void delete(){opaqueTimer.close();translucentTimer.close();pipeline.delete();sections.destroy();uploadStream.delete();if(downloadStream!=null)downloadStream.delete();}
}
