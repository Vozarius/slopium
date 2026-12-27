package dev.slopium.mixin;
import dev.slopium.terrain.TerrainBackend;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value=RenderSection.class,remap=false)
public abstract class TerrainSectionMixin {
    @Inject(method="delete",at=@At("HEAD"))
    private void slopium$remove(CallbackInfo ci){if(TerrainBackend.active())TerrainBackend.renderer().deleteSection((RenderSection)(Object)this);}
}
