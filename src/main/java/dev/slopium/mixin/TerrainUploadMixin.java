package dev.slopium.mixin;
import dev.slopium.terrain.TerrainBackend;
import net.caffeinemc.mods.sodium.client.render.chunk.region.*;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.*;
import net.caffeinemc.mods.sodium.client.gl.device.CommandList;
import java.util.Collection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value=RenderRegionManager.class,remap=false)
public abstract class TerrainUploadMixin {
    // The vertex format belongs to this manager's builders. A failed renderer is
    // detached immediately, but the rest of the batch still uses the NV layout.
    @Unique private final boolean slopium$nvFormat = TerrainBackend.active();
    @Inject(method="uploadResults(Lnet/caffeinemc/mods/sodium/client/gl/device/CommandList;Lnet/caffeinemc/mods/sodium/client/render/chunk/region/RenderRegion;Ljava/util/Collection;)V",at=@At("HEAD"),cancellable=true)
    private void slopium$upload(CommandList commands,RenderRegion region,Collection<BuilderTaskOutput> results,CallbackInfo ci){
        if(!slopium$nvFormat)return;
        ci.cancel();
        if(!TerrainBackend.active())return;
        try{if(TerrainBackend.unsupported!=null)throw new IllegalStateException(TerrainBackend.unsupported);for(var result:results){
            if (!(result instanceof ChunkBuildOutput mesh)) throw new IllegalStateException("Unsupported terrain build output: "+result.getClass().getName());
            TerrainBackend.renderer().uploadBuildResult(mesh);
        }}
        catch(RuntimeException|LinkageError ex){TerrainBackend.fail(ex);}
    }
}
