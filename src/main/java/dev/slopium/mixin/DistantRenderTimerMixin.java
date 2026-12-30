package dev.slopium.mixin;

import dev.slopium.client.Telemetry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional first DH terrain pass only. Queries are collected asynchronously by Telemetry. */
@Pseudo
@Mixin(targets="com.seibel.distanthorizons.core.render.renderer.LodRenderer", remap=false)
abstract class DistantRenderTimerMixin {
    // Leave DH's setup, clearing, uploads, resource lifetime and compositing intact.
    @Inject(method={"renderTerrain(Lcom/seibel/distanthorizons/api/interfaces/render/renderDef/IDhApiTerrainRenderer;Lcom/seibel/distanthorizons/core/render/RenderBufferHandler;Lcom/seibel/distanthorizons/core/render/RenderParam;Lcom/seibel/distanthorizons/api/enums/rendering/EDhApiTerrainRenderPass;)V",
        "renderTerrain(Lcom/seibel/distanthorizons/core/wrapperInterfaces/render/renderPass/IDhTerrainRenderer;Lcom/seibel/distanthorizons/core/render/RenderBufferHandler;Lcom/seibel/distanthorizons/core/render/RenderParams;ZLcom/seibel/distanthorizons/core/wrapperInterfaces/minecraft/IProfilerWrapper;)V"},
        at=@At("HEAD"), cancellable=true, require=0)
    private void slopium$terrain(CallbackInfo ci) {
        if(dev.slopium.visibility.DistantWall.skip()) ci.cancel();
    }

    @Unique private boolean slopium$timing;

    @Inject(method="render", at=@At("HEAD"), require=0)
    private void slopium$start(CallbackInfo ci) {
        Telemetry.drawCpu(true,true);
        slopium$timing=Telemetry.beginDraw(Telemetry.DH);
    }

    @Inject(method="render", at=@At("RETURN"), require=0)
    private void slopium$stop(CallbackInfo ci) {
        Telemetry.drawCpu(true,false);
        if (slopium$timing) Telemetry.endDraw(Telemetry.DH);
    }
}
