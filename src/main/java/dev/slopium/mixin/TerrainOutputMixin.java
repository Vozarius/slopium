package dev.slopium.mixin;
import dev.slopium.terrain.sodiumCompat.*;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value=ChunkBuildOutput.class,remap=false)
public abstract class TerrainOutputMixin implements IRepackagedResult {
    @Unique private RepackagedSectionOutput slopium$output;
    public RepackagedSectionOutput getOutput(){return slopium$output;}
    public void set(RepackagedSectionOutput value){slopium$output=value;}
    @Inject(method="<init>",at=@At("TAIL"))
    private void slopium$pack(CallbackInfo ci){if(dev.slopium.terrain.TerrainBackend.active())slopium$output=SodiumResultCompatibility.repackage((ChunkBuildOutput)(Object)this);}
    @Inject(method="destroy",at=@At("HEAD"))
    private void slopium$free(CallbackInfo ci){if(slopium$output!=null){slopium$output.delete();slopium$output=null;}}
}
