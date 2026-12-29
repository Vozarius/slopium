package dev.slopium.mixin;

import dev.slopium.client.SlopiumConfig;
import dev.slopium.visibility.CullingSnapshot;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(targets="dev.tr7zw.entityculling.EntityCullingModBase",remap=false)
public abstract class EntityCullingSnapshotMixin {
    @Unique private WeakReference<CullingSnapshot<?,?>> slopium$last;

    @ModifyVariable(method="clientTick", at=@At("STORE"), index=6, name="blockEntities",require=0)
    private Map<?,?> slopium$reserve(Map<?,?> map) {
        if (map.getClass() != HashMap.class || !map.isEmpty() || !SlopiumConfig.get().enabled) return map;
        return new CullingSnapshot<>(slopium$last == null ? null : slopium$last.get());
    }

    @ModifyArg(method="clientTick",at=@At(value="INVOKE",
        target="Ldev/tr7zw/entityculling/CullTask;setBlockEntities(Ljava/util/Map;)V"),index=0,require=0)
    private Map<?,?> slopium$publish(Map<?,?> map) {
        if (map instanceof CullingSnapshot<?,?> snapshot) {
            snapshot.seal();
            slopium$last = new WeakReference<>(snapshot);
        }
        return map;
    }
}
