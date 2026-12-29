package dev.slopium.visibility;
import dev.engine_room.flywheel.api.instance.*;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.visual.Visual;
import dev.engine_room.flywheel.api.visualization.*;
import net.minecraft.core.Vec3i;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
/** Track the context used by a whole block visual, including recyclers and nested embeddings.
 * Crumbling lists are incomplete (e.g. conveyor boxes/guards); never use them as ownership lists. */
public final class OwnedInstances implements VisualOcclusionState {
    public final net.minecraft.world.level.block.entity.BlockEntity block;
    volatile long lastGranted=Long.MIN_VALUE;
    private volatile boolean frozen;
    private volatile long frozenUntil;
    public OwnedInstances(net.minecraft.world.level.block.entity.BlockEntity block){this.block=block;}
    public void slopium$setOccluded(boolean value,long frame){slopium$setOccludedUntil(value,frame,frame);}
    public void slopium$setOccludedUntil(boolean value,long frame,long until){
        if(!value && frozen) lastGranted=Long.MIN_VALUE;
        frozenUntil=until;
        frozen=value;
    }
    public boolean slopium$isOccluded(long frame){return frozen&&frame<=frozenUntil;}
    private static final Map<Visual,OwnedInstances> OWNERS=new ConcurrentHashMap<>();
    // Animation-only owners never wrap a context. Visible owners may never receive hide(),
    // so lifetime must follow the actual handles rather than an unbounded pending queue.
    private Map<InstanceHandle,Instance> live;
    private volatile Queue<Instance> hiddenAtCreation;
    private volatile boolean hiding;
    public static int mode(){
        var c=dev.slopium.client.SlopiumConfig.get();
        if(!c.enabled)return 0;
        if(c.disableFlywheelRendering||c.occludeFlywheel||c.cameraCulling)return 2;
        return c.occludeCreateAnimations||c.freezeCreateAnimations||c.throttleCreateVisuals?1:0;
    }
    public static boolean required(){return mode()!=0;}
    public static void register(Visual visual,OwnedInstances owner){
        if(visual instanceof VisualOwnerAccess direct)direct.slopium$owner(owner);
        else if(visual!=null)OWNERS.put(visual,owner);
    }
    public static OwnedInstances get(Visual visual){return visual instanceof VisualOwnerAccess direct?direct.slopium$owner():OWNERS.get(visual);}
    public static void remove(Visual visual){if(visual instanceof VisualOwnerAccess direct)direct.slopium$owner(null);else OWNERS.remove(visual);}
    public void hiding(boolean value){ hiding=value; }
    // Standard Flywheel handles already carry the visibility bit and are
    // enumerated from live. Only foreign, untagged handles need a queue.
    private synchronized void rememberForeign(Instance instance) {
        if(hiddenAtCreation==null) hiddenAtCreation=new ConcurrentLinkedQueue<>();
        hiddenAtCreation.add(instance);
    }
    public void release(InstanceHandle handle) {
        if(live!=null)live.remove(handle);
    }
    public boolean owns(Instance instance) {
        return !(instance.handle() instanceof InstanceOwnership tag) || tag.slopium$owner()==this;
    }
    public void drainHidden(Consumer<Instance> action){
        if(hiddenAtCreation==null)return;
        Instance next;while((next=hiddenAtCreation.poll())!=null)if(owns(next))action.accept(next);
    }
    private <I extends Instance> I track(I instance){
        if(instance.handle() instanceof InstanceOwnership tag) {
            var old=tag.slopium$owner();
            if(old!=this) {
                if(old!=null)old.release(instance.handle());
                if(tag.slopium$hidden()) { instance.setVisible(true);tag.slopium$hidden(false); }
                tag.slopium$owner(this);
            }
        }
        live.put(instance.handle(),instance);
        if(hiding&&InstanceVisibility.isVisible(instance)){
            instance.setVisible(false);
            if(instance.handle() instanceof InstanceOwnership tag)tag.slopium$hidden(true);
            else rememberForeign(instance);
        }
        return instance;
    }
    public void forEach(Consumer<Instance> action){
        if(live==null)return;
        var it=live.values().iterator();while(it.hasNext()){
            Instance instance=it.next();
            if(!owns(instance)){it.remove();continue;}
            if(instance.handle() instanceof dev.engine_room.flywheel.backend.engine.InstanceHandleImpl<?> h&&h.index<0){it.remove();continue;}
            action.accept(instance);
        }
    }
    public VisualizationContext wrap(VisualizationContext delegate){
        if(live==null)live=new ConcurrentHashMap<>(4);
        return new Context(delegate);
    }
    private class Context implements VisualizationContext {
        final VisualizationContext delegate;
        private final InstancerProvider provider=new InstancerProvider(){
            public <I extends Instance> Instancer<I> instancer(InstanceType<I> type,Model model,int bias){
                Instancer<I> original=delegate.instancerProvider().instancer(type,model,bias);
                return new Instancer<>(){
                    public I createInstance(){return track(original.createInstance());}
                    public void stealInstance(I instance){original.stealInstance(instance);track(instance);}
                };
            }
        };
        Context(VisualizationContext delegate){this.delegate=delegate;}
        public InstancerProvider instancerProvider(){return provider;}
        public Vec3i renderOrigin(){return delegate.renderOrigin();}
        public VisualEmbedding createEmbedding(Vec3i origin){return new Embedding(delegate.createEmbedding(origin));}
    }
    private final class Embedding extends Context implements VisualEmbedding {
        private final VisualEmbedding embedding;
        Embedding(VisualEmbedding embedding){super(embedding);this.embedding=embedding;}
        public void transforms(org.joml.Matrix4fc pose,org.joml.Matrix3fc normal){embedding.transforms(pose,normal);}
        public void delete(){embedding.delete();}
    }
}
