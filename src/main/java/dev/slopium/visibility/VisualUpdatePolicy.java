package dev.slopium.visibility;
import dev.engine_room.flywheel.api.visual.*;
import dev.slopium.client.*;
import dev.slopium.mixin.VisualBlockEntityAccess;
/** Worker reads: one selection lookup, published visibility flag and camera distance. No traces. */
public final class VisualUpdatePolicy {
    public static boolean allow(Visual visual,DynamicVisual.Context context){
        return decide(visual,context)!=0;
    }
    // Zero retains the current instance, one runs normally, two measures a distant callback.
    public static int decide(Visual visual,DynamicVisual.Context context){
        var c=SlopiumConfig.get();if(!c.enabled)return 1;
        if(!c.freezeCreateAnimations&&!c.occludeCreateAnimations
                &&(context==null||!c.throttleCreateVisuals))return 1;
        var owner=OwnedInstances.get(visual);
        for(int n=0;owner==null&&n<8&&visual instanceof WrappedVisualAccess wrapper;n++){var next=wrapper.slopium$delegateVisual();if(next==null||next==visual)return 1;visual=next;}
        var state=owner!=null?owner:visual instanceof VisualOcclusionState s?s:null;
        long frame=Slopium.frame();
        boolean paused=(c.freezeCreateAnimations||c.occludeCreateAnimations)
            && state!=null && state.slopium$isOccluded(frame);
        if (!paused && (context==null || !c.throttleCreateVisuals)) return 1;
        var be=owner!=null?owner.block:visual instanceof VisualBlockEntityAccess access?access.slopium$getBlockEntity():null;
        if(!ProcessedBlocks.allows(be))return 1;
        if(be.getLevel()==null||!be.getLevel().isClientSide||(be instanceof com.simibubi.create.foundation.blockEntity.SmartBlockEntity smart&&smart.isVirtual()))return 1;
        if(paused)return skipped(c);
        var pos=be.getBlockPos();
        double radius=c.createVisualDistance+4.0;
        int interval=c.createVisualInterval;
        double distance=pos.distToCenterSqr(context.camera().getPosition());
        if(interval<=1 || !(distance>radius*radius))return 1;
        int budget=c.createVisualBudgetUs;
        if(budget<=0 || owner==null)
            return Math.floorMod(frame+pos.hashCode(),interval)==0 || SableGuard.protects(be.getLevel(),pos) ? 1 : skipped(c);
        if(SableGuard.protects(be.getLevel(),pos))return 1;
        int period=VisualBudget.period(distance,radius,interval);
        if(owner.lastGranted!=Long.MIN_VALUE && !VisualBudget.due(frame,VisualBudget.phase(pos.hashCode()),period))
            return skipped(c);
        return VisualBudget.reserve(frame,owner,period,budget) ? 2 : skipped(c);
    }
    private static int skipped(SlopiumConfig c){if(c.diagnostics)SlopiumStats.CREATE_VISUALS_SKIPPED.increment();return 0;}
}
