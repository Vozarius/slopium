package dev.slopium.factory;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.util.ArrayList;

/** Only in the isolated benchmark. Never persist ImmediatelyFast settings.
 * Compare A B B A / B A A B in one view. Assign each frame to the mode
 * that produced it, switching only after the frame has finished. */
public final class UploadTrial implements AutoCloseable {
    private static final boolean REVERSE = Boolean.getBoolean("slopium.uploadReverse");
    private static UploadTrial active;
    private static long started;
    private long calls, nanos;
    public static void beginUpload() {
        if (active != null) started = System.nanoTime();
    }
    public static void endUpload() {
        if (active == null) return;
        active.nanos += System.nanoTime() - started;
        active.calls++;
    }
    private static final long WINDOW = 2_500_000_000L;
    private static final boolean[] FAST = {true,false,false,true,false,true,true,false};
    private final Object config;
    private final Field flag;
    private final boolean original;
    private final int phase;
    private int group;
    private final ArrayList<Long> frames = new ArrayList<>();
    private boolean closed;

    UploadTrial(int phase) throws ReflectiveOperationException {
        this.phase = phase;
        if (Boolean.getBoolean("slopium.factoryStream")) {
            config = null;
            flag = Class.forName("dev.slopium.client.GeometryStream").getField("enabled");
        } else {
            config = Class.forName("net.raphimc.immediatelyfast.ImmediatelyFast").getField("runtimeConfig").get(null);
            flag = config.getClass().getField("fast_buffer_upload");
        }
        original = flag.getBoolean(config);
        flag.setBoolean(config,FAST[0] ^ REVERSE);
        active = this;
    }

    void record(long elapsed, long duration) throws IllegalAccessException {
        frames.add(duration);
        if (elapsed < WINDOW * (group+1) || group == FAST.length-1) return;
        report();
        flag.setBoolean(config,FAST[++group] ^ REVERSE);
    }

    private void report() throws IllegalAccessException {
        if (frames.isEmpty()) return;
        if (flag.getBoolean(config) != (FAST[group] ^ REVERSE)) throw new AssertionError("Upload mode changed");
        long[] times = frames.stream().mapToLong(Long::longValue).sorted().toArray();
        long sum = java.util.Arrays.stream(times).sum();
        LogUtils.getLogger().info("FACTORY upload window={} phase={} fast={} n={} ns={} p95ms={} uploads={} uploadNs={}",
            group,phase,FAST[group] ^ REVERSE,times.length,sum,times[times.length*95/100]/1e6,calls,nanos);
        calls = nanos = 0;
        frames.clear();
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        active = null;
        try {
            try { report(); }
            finally { flag.setBoolean(config,original); }
        } catch (IllegalAccessException ex) { throw new AssertionError(ex); }
    }
}
