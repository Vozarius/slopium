package dev.slopium.mixin;

import dev.slopium.client.SlopiumConfig;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=EntityRenderDispatcher.class,priority=1200)
abstract class SsrdEntityMixin {
    // SSRD 2.1.3 only enters the reflection branch when its classification is
    // already true. Success, absence and exceptions all return that same value.
    @Dynamic
    @Inject(method="ssd$isSubLevelEntity",remap=false,require=0,cancellable=true,
        at=@At("HEAD"))
    private void slopium$known(Entity e, CallbackInfoReturnable<Boolean> result) {
        var c=SlopiumConfig.get();
        if(c.enabled && c.ssrdShortcut) result.setReturnValue(dev.slopium.visibility.SsrdTypes.test(e));
    }
}
