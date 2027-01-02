package dev.slopium.visibility;
import dev.slopium.client.SlopiumConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
/** Section policy only. Visibility lives on the GPU; there is no CPU shadow mask. */
public final class SectionVisibility {
    private SectionVisibility() {}
    public static boolean active(){var c=SlopiumConfig.get();return !dev.slopium.terrain.TerrainBackend.active()&&c.enabled&&c.visibleSections&&c.gpuGlassCulling;}
    public static int minimum(){return SectionRange.minimum(SlopiumConfig.get().minimumSections,Minecraft.getInstance().options.renderDistance().get());}
    public static void resetCounters(){GpuSections.resetCounters();}
    public static void clear(){GpuSections.invalidate();}
    public static String describe(BlockPos p){return "Section "+(p.getX()>>4)+", "+(p.getY()>>4)+", "+(p.getZ()>>4)+" | minimum="+minimum()+" | "+GpuSections.describe(p);}
    public static String status(){
        var c=SlopiumConfig.get();
        var reason=dev.slopium.client.Slopium.loaded("iris") || dev.slopium.client.Slopium.loaded("oculus")
            ? "Iris/Oculus loaded, section shaders unavailable"
            : !c.enabled ? "Slopium disabled"
            : dev.slopium.terrain.TerrainBackend.active() ? "NV terrain"
            : !c.gpuGlassCulling ? "GPU depth disabled"
            : !c.visibleSections ? "section mask disabled" : "requested";
        return GpuSections.status()+" | "+reason+" | current="+GpuSections.current()
            +" | CPU indoor="+c.roomSections+" | sealed="+RoomSections.closed+" | glass="+RoomSections.glassClosed;
    }
}
