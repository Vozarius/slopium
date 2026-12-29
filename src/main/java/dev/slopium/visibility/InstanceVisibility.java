package dev.slopium.visibility;

import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.visual.BlockEntityVisual;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Consumer;

/** Restore only currently owned instances that Slopium hid; preserve existing invisibility. */
public final class InstanceVisibility implements Consumer<Instance> {
    private Set<Instance> owned, present;
    private void remember(Instance instance) {
        if(owned==null) owned=Collections.newSetFromMap(new IdentityHashMap<>(4));
        owned.add(instance);
    }
    private int newlyHidden;
    private OwnedInstances owner;

    public void accept(Instance instance) {
        if (instance == null) return;
        if (owner!=null && instance.handle() instanceof InstanceOwnership tag) {
            if (isVisible(instance)) {
                instance.setVisible(false);
                tag.slopium$hidden(true);
                newlyHidden++;
            }
            return;
        }
        if(present==null) present=Collections.newSetFromMap(new IdentityHashMap<>(4));
        present.add(instance);
        if (isVisible(instance)) {
            instance.setVisible(false);
            remember(instance);
            newlyHidden++;
        }
    }

    static boolean isVisible(Instance instance) {
        var handle = instance.handle();
        // Flywheel 1.0.6 isVisible() checks only AbstractInstancer. Indirect uses
        // InstancePage as its live handle state, so the public method reports false.
        // Recognize only this audited live state, never arbitrary non-deleted states.
        if (handle instanceof dev.engine_room.flywheel.backend.engine.InstanceHandleImpl<?> flywheel
                && flywheel.state != null && flywheel.state.getClass().getName().equals(
                    "dev.engine_room.flywheel.backend.engine.indirect.IndirectInstancer$InstancePage")) return true;
        return handle.isVisible();
    }

    /** Refresh the audited delegate, never a wrapper's additional behaviour geometry. */
    public int hide(BlockEntityVisual<?> visual) {
        if(present!=null) present.clear();
        newlyHidden=0;
        visual.collectCrumblingInstances(this);
        return finish();
    }

    private int finish() {
        if(owned!=null) {
            if(present==null) owned.clear();
            else owned.retainAll(present);
        }
        if(present!=null) present.clear();
        return newlyHidden;
    }

    public int size() { return owned==null ? 0 : owned.size(); }

    public int hide(OwnedInstances instances) {
        owner=instances;
        instances.hiding(true);
        instances.drainHidden(this::remember);
        newlyHidden=0;
        instances.forEach(this);
        return finish();
    }

    private static void restoreTagged(Instance instance) {
        if (instance.handle() instanceof InstanceOwnership tag && tag.slopium$hidden()) {
            instance.setVisible(true);
            tag.slopium$hidden(false);
        }
    }

    public void restore() {
        if(owner!=null) {
            owner.hiding(false);
            // forEach excludes retired and transferred handles. An instance
            // hidden by Create itself does not carry our tag.
            owner.forEach(InstanceVisibility::restoreTagged);
            owner.drainHidden(this::remember);
        }
        if(owned!=null) {
            for (var instance : owned) {
                if(owner!=null&&!owner.owns(instance)) continue;
                if(instance.handle() instanceof dev.engine_room.flywheel.backend.engine.InstanceHandleImpl<?> h
                        && h.index<0) continue;
                instance.setVisible(true);
            }
            owned.clear();
        }
        owner=null;
        if(present!=null) present.clear();
    }
}
