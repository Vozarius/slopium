package dev.slopium.visibility;

import java.util.concurrent.atomic.AtomicLong;

/** Shared allowance for distant frame callbacks. The renderer retains the previous instance. */
public final class VisualBudget {
    private VisualBudget() {}
    private static volatile long frame=Long.MIN_VALUE;
    private static final AtomicLong spent=new AtomicLong();
    private static volatile long estimate=800;
    private static long holdback;
    private static final java.util.concurrent.atomic.LongAdder admitted=new java.util.concurrent.atomic.LongAdder();
    private static final java.util.concurrent.atomic.LongAdder limited=new java.util.concurrent.atomic.LongAdder();
    private static final java.util.concurrent.atomic.LongAdder overdue=new java.util.concurrent.atomic.LongAdder();

    // Called at the Flywheel barrier, before scheduling this frame's worker tasks.
    public static void begin(long id) {
        if(id==frame) return;
        long grants=admitted.sum();
        if(grants>8) {
            estimate=Math.clamp((estimate*3+spent.get()/grants)/4,100L,5000L);
            // Mandatory callbacks are distributed across the pass. Hold back
            // capacity instead of exhausting it on the first worker batch.
            holdback=(holdback*3+overdue.sum()*estimate)/4;
        } else holdback=0;
        spent.set(0);
        admitted.reset(); limited.reset(); overdue.reset();
        frame=id;
    }

    static int period(double distanceSq, double radius, int interval) {
        // A gradual transition from full rate to the configured interval.
        if(distanceSq<=radius*radius) return 1;
        double band=Math.max(16,radius);
        if(distanceSq<(radius+band)*(radius+band)) return Math.max(2,(interval+2)/3);
        if(distanceSq<(radius+2*band)*(radius+2*band)) return Math.max(2,(interval*2+2)/3);
        return interval;
    }

    static int phase(int hash) {
        hash ^= hash >>> 16;
        hash *= 0x7feb352d;
        hash ^= hash >>> 15;
        return hash & Integer.MAX_VALUE;
    }

    static boolean due(long id, int phase, int period) { return (id+phase)%period==0; }

    static boolean reserve(long id, OwnedInstances owner, int period, int budgetUs) {
        if(frame!=id) return true;
        boolean late=owner.lastGranted!=Long.MIN_VALUE && id-owner.lastGranted>=2L*period;
        // The middle ring cannot consume the last third of the nearer allowance.
        long limit=budgetUs*1000L;
        if(period>=6) limit=limit*2/3;
        long cost=estimate;
        if(owner.lastGranted!=Long.MIN_VALUE && !late) {
            long remaining=Math.max(0,holdback-overdue.sum()*cost);
            if(spent.getAndAdd(cost)+Math.min(remaining,limit/2)>=limit) {
                spent.addAndGet(-cost);
                limited.increment();
                return false;
            }
        } else spent.addAndGet(cost);
        if(late) overdue.increment();
        owner.lastGranted=id;
        admitted.increment();
        return true;
    }

    /** Charge only synchronous work. Asynchronous subplans own their own completion. */
    public static void finish(long start) {
        spent.addAndGet(System.nanoTime()-start-estimate);
    }
    public static String report(long id) {
        if(frame!=id) return "0\t0\t0\t0";
        return admitted.sum()+"\t"+limited.sum()+"\t"+overdue.sum()+"\t"+spent.get()/1000;
    }
}
