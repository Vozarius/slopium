package dev.slopium.factory.mixin;

import dev.slopium.factory.CityGpu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="dev.engine_room.flywheel.backend.engine.indirect.IndirectDrawManager",remap=false)
abstract class CityGpuMixin {
    @Inject(method="render",at=@At("HEAD"),require=0)
    private void city$begin(CallbackInfo ci){CityGpu.point(0);}
    @Inject(method="render",at=@At(value="INVOKE",target="Ldev/engine_room/flywheel/backend/engine/indirect/DepthPyramid;generate()V"),require=0)
    private void city$depth(CallbackInfo ci){CityGpu.point(1);}
    @Inject(method="render",at=@At(value="INVOKE",target="Ldev/engine_room/flywheel/backend/engine/indirect/IndirectCullingGroup;submitSolid()V"),require=0)
    private void city$solid(CallbackInfo ci){CityGpu.point(2);}
    @Inject(method="render",at=@At(value="INVOKE",target="Ldev/engine_room/flywheel/backend/engine/indirect/OitFramebuffer;prepare()V"),require=0)
    private void city$oit(CallbackInfo ci){CityGpu.point(3);}
    @Inject(method="render",at=@At("RETURN"),require=0)
    private void city$end(CallbackInfo ci){CityGpu.point(4);}
}
