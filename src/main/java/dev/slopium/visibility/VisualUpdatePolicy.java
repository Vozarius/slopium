package dev.slopium.visibility;
import dev.engine_room.flywheel.api.visual.*;
import dev.slopium.client.*;
import dev.slopium.mixin.VisualBlockEntityAccess;
/** Worker reads: one selection lookup, published visibility flag and camera distance. No traces. */
public final class VisualUpdatePolicy {
    public static boolean allow(Visual visual,DynamicVisual.Context context){
        var c=SlopiumConfig.get();if(!c.enabled)return true;
        if(!c.freezeCreateAnimations&&!c.occludeCreateAnimations
                &&(context==null||!c.throttleCreateVisuals))return true;
        var owner=OwnedInstances.get(visual);
        for(int n=0;owner==null&&n<8&&visual instanceof WrappedVisualAccess wrapper;n++){var next=wrapper.slopium$delegateVisual();if(next==null||next==visual)return true;visual=next;}
        var state=owner!=null?owner:visual instanceof VisualOcclusionState s?s:null;
        long frame=Slopium.frame();
        boolean paused=(c.freezeCreateAnimations||c.occludeCreateAnimations)
            && state!=null && state.slopium$isOccluded(frame);
        if (!paused && (context==null || !c.throttleCreateVisuals)) return true;
        var be=owner!=null?owner.block:visual instanceof VisualBlockEntityAccess access?access.slopium$getBlockEntity():null;
        if(!ProcessedBlocks.allows(be))return true;
        if(be.getLevel()==null||!be.getLevel().isClientSide||(be instanceof com.simibubi.create.foundation.blockEntity.SmartBlockEntity smart&&smart.isVirtual()))return true;
        if(paused)return skipped(c);
        var pos=be.getBlockPos();
        double radius=c.createVisualDistance+4.0;
        int interval=c.createVisualInterval;
        if(interval<=1 || !(pos.distToCenterSqr(context.camera().getPosition())>radius*radius))return true;
        // Packed BlockPos has Y in its low 12 bits. Modulo 4 would wake the whole
        // conveyor floor at once. hashCode mixes X, Y and Z without allocation.
        return Math.floorMod(frame+pos.hashCode(),interval)==0
            || SableGuard.protects(be.getLevel(),pos) || skipped(c);
    }
    private static boolean skipped(SlopiumConfig c){if(c.diagnostics)SlopiumStats.CREATE_VISUALS_SKIPPED.increment();return false;}
}
