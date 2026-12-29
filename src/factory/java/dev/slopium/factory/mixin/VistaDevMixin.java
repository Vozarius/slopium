package dev.slopium.factory.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

// Match production Vista in this dev-only fixture. Keep explicit render_debug.
@Pseudo
@Mixin(targets="net.mehvahdjukaar.vista.configs.ClientConfigs",remap=false)
public abstract class VistaDevMixin {
    @ModifyExpressionValue(method="rendersDebug",at=@At(value="INVOKE",
        target="Lnet/mehvahdjukaar/moonlight/api/platform/PlatHelper;isDev()Z"), require=0)
    private static boolean slopium$productionDebug(boolean dev) {
        return dev && !"triple".equals(System.getProperty("slopium.factoryMode"));
    }
}
