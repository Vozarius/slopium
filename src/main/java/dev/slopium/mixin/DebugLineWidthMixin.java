package dev.slopium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.slopium.client.SlopiumConfig;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DebugScreenOverlay.class)
public abstract class DebugLineWidthMixin {
    // Vanilla measures each string for the background, then again for text.
    // Scope identity reuse to one column draw, never across resource reloads.
    @Unique private final Reference2IntOpenHashMap<String> slopium$widths = new Reference2IntOpenHashMap<>();

    @Inject(method="renderLines", at={@At("HEAD"), @At("RETURN")}, require=0)
    private void slopium$resetWidths(CallbackInfo ci) { slopium$widths.clear(); }

    @WrapOperation(method="renderLines", at=@At(value="INVOKE",
        target="Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I"), require=0)
    private int slopium$measureOnce(Font font, String line, Operation<Integer> original) {
        if (!SlopiumConfig.get().enabled) return original.call(font,line);
        int width = slopium$widths.getOrDefault(line,-1);
        if (width < 0) {
            width = original.call(font,line);
            slopium$widths.put(line,width);
        }
        return width;
    }
}
