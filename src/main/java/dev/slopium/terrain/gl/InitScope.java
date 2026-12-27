// Nvidium terrain source port and adaptations, LGPL-3.0. See THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain.gl;
import java.util.*;
/** Rollback partial GL allocation on shader/driver failure, on the owning render thread. */
public final class InitScope implements AutoCloseable {
    private static InitScope current;
    private final List<Runnable> rollback=new ArrayList<>();
    private boolean committed;
    public InitScope(){if(current!=null)throw new IllegalStateException("Nested terrain init");current=this;}
    public static void track(GlObject object){if(current!=null)current.rollback.add(()->{if(!object.isFreed())object.free();});}
    public static void onFailure(Runnable action){if(current!=null)current.rollback.add(action);}
    public static int sampler(){int id=org.lwjgl.opengl.GL33C.glGenSamplers();onFailure(()->org.lwjgl.opengl.GL33C.glDeleteSamplers(id));return id;}
    public static dev.slopium.framegen.GpuTimer timer(){var timer=new dev.slopium.framegen.GpuTimer();onFailure(timer::close);return timer;}
    public void commit(){committed=true;rollback.clear();}
    public void close(){current=null;if(!committed)for(int i=rollback.size()-1;i>=0;i--)try{rollback.get(i).run();}catch(RuntimeException ignored){}}
}
