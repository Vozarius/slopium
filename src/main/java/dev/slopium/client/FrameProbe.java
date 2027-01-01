package dev.slopium.client;

import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.Block;

/** One render thread. A loop includes both event buses and presentation.
 * A section time is inclusive wall time, never an estimate from stack counts. */
public final class FrameProbe {
    public enum Phase { TASKS, TICK, PRE, DRAW, POST, PRESENT, TAIL }
    private static volatile FrameProbe active;
    private final Thread client=Thread.currentThread();
    private final Consumer<String> output;
    private final long origin;
    private final com.sun.management.ThreadMXBean threads;
    private final long[] elapsed=new long[Phase.values().length];
    private long start,last,cpu,allocated,firstFrame,drawFrame;
    private Phase phase;
    private boolean detailed;
    private long tracksStart,tracksNs;
    private int tracksCalls,refreshes;
    private final Map<Block,Cost> ticks=new IdentityHashMap<>(),renders=new IdentityHashMap<>(),owners=new IdentityHashMap<>();
    private static final class Cost {
        long ns,max;
        int calls,empty;
    }
    private Cost current,refreshCost;
    private long refreshStart;
    private long call;
    private int invalid;
    FrameProbe(long origin,Consumer<String> output) {
        this.origin=origin;
        this.output=output;
        com.sun.management.ThreadMXBean bean;
        try { bean=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class); }
        catch(RuntimeException|LinkageError unavailable) {bean=null;}
        threads=bean;
    }
    void install(){active=this;}
    static void stop(){active=null;}
    private long cpu() {
        try {return threads==null?-1:threads.getCurrentThreadCpuTime();}
        catch(RuntimeException ignored){return -1;}
    }
    private long bytes() {
        try {return threads==null?-1:threads.getCurrentThreadAllocatedBytes();}
        catch(RuntimeException ignored){return -1;}
    }
    static long delta(long a,long b){return a<0 || b<a?-1:b-a;}
    public static void beginLoop(){
        var p=active;
        if(p==null || Thread.currentThread()!=p.client)return;
        p.start=p.last=System.nanoTime();
        p.cpu=p.cpu();p.allocated=p.bytes();
        p.phase=Phase.TASKS;
        p.firstFrame=p.drawFrame=0;
        p.detailed=ThreadLocalRandom.current().nextInt(12)==0;
        Arrays.fill(p.elapsed,0);
        p.tracksStart=p.tracksNs=p.call=0;
        p.tracksCalls=p.refreshes=p.invalid=0;
        p.current=p.refreshCost=null;
        p.refreshStart=0;
        p.ticks.clear();p.renders.clear();p.owners.clear();
    }
    static void frame(long frame){
        var p=active;
        if(p==null || p.start==0)return;
        if(p.firstFrame==0)p.firstFrame=frame;
        p.drawFrame=frame;
    }
    public static void phase(Phase next){
        var p=active;
        if(p==null || p.start==0 || p.client!=Thread.currentThread())return;
        long now=System.nanoTime();
        p.elapsed[p.phase.ordinal()]+=now-p.last;
        p.last=now;p.phase=next;
    }
    public static void endLoop(){
        var p=active;
        if(p==null || p.start==0 || p.client!=Thread.currentThread())return;
        phase(Phase.TAIL);
        p.flush();
        p.start=0;
    }
    private void flush(){
        long used=delta(cpu,cpu()),allocatedBytes=delta(allocated,bytes());
        long id=firstFrame==drawFrame?drawFrame:-1;
        var line=new StringBuilder("loop\t").append(id).append('\t').append((start-origin)/1000)
            .append('\t').append((last-start)/1000).append('\t').append(used<0?-1:used/1000)
            .append('\t').append(allocatedBytes);
        for(long time:elapsed)line.append('\t').append(time/1000);
        if(call!=0 || tracksStart!=0 || refreshStart!=0)invalid++;
        output.accept(line.append('\t').append(detailed).append('\t').append(invalid).append('\t')
            .append(tracksCalls).append('\t').append(tracksNs/1000).append('\t').append(refreshes).toString());
        if(detailed && invalid==0){
            emit(id,"tick",ticks);
            emit(id,"dispatch",renders);
            emit(id,"tracks",owners);
        }
    }
    private void emit(long id,String kind,Map<Block,Cost> costs){
        costs.forEach((b,c)->output.accept("blockCost\t"+id+"\t"+kind+"\t"+BuiltInRegistries.BLOCK.getKey(b)
            +"\t"+c.calls+"\t"+c.ns+"\t"+c.max+"\t"+c.empty));
    }
    public static void enter(BlockEntity be,boolean tick){
        var p=active;
        if(p==null || !p.detailed || p.client!=Thread.currentThread() || p.start==0)return;
        if(p.call!=0)p.invalid++;
        p.current=(tick?p.ticks:p.renders).computeIfAbsent(be.getBlockState().getBlock(),b->new Cost());
        p.call=System.nanoTime();
    }
    public static void leave(){
        var p=active;
        if(p==null || !p.detailed || p.client!=Thread.currentThread() || p.start==0)return;
        if(p.call==0){p.invalid++;return;}
        long time=System.nanoTime()-p.call;
        p.call=0;
        var cost=p.current;
        cost.calls++;cost.ns+=time;cost.max=Math.max(cost.max,time);
    }
    public static void tracks(boolean begin){
        var p=active;
        if(p==null || p.client!=Thread.currentThread() || p.start==0)return;
        if(begin){p.tracksStart=System.nanoTime();p.tracksCalls++;}
        else if(p.tracksStart!=0){p.tracksNs+=System.nanoTime()-p.tracksStart;p.tracksStart=0;}
    }
    public static boolean refreshing(){
        var p=active;
        if(p==null || p.client!=Thread.currentThread() || p.start==0)return false;
        p.refreshes++;
        return p.detailed;
    }
    public static void owner(BlockEntity be,boolean empty){
        var p=active;
        if(p==null || be==null)return;
        var c=p.owners.computeIfAbsent(be.getBlockState().getBlock(),b->new Cost());
        c.calls++;
        if(empty)c.empty++;
        if(p.refreshStart!=0)p.invalid++;
        p.refreshCost=c;
        p.refreshStart=System.nanoTime();
    }
    public static void refreshed(){
        var p=active;
        if(p==null || !p.detailed || p.client!=Thread.currentThread() || p.refreshStart==0)return;
        long ns=System.nanoTime()-p.refreshStart;
        p.refreshStart=0;
        p.refreshCost.ns+=ns;p.refreshCost.max=Math.max(p.refreshCost.max,ns);
    }
}
