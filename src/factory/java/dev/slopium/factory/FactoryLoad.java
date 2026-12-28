package dev.slopium.factory;

import com.mojang.logging.LogUtils;
import java.lang.management.ManagementFactory;
import java.util.*;

/** Optional once-per-second CPU sampling with no stack capture, retransformation or JFR. */
final class FactoryLoad {
    private final com.sun.management.ThreadMXBean threads = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
    private final com.sun.management.OperatingSystemMXBean os = ManagementFactory.getPlatformMXBean(com.sun.management.OperatingSystemMXBean.class);
    private final Map<Long,Long> previous = new HashMap<>();
    private final Map<Long,String> names = new HashMap<>();
    private long time, gc, ticks, render;
    private int frames;
    private double gpu;
    private final Map<Object,Long> oldStages = new HashMap<>();

    void sample(long now, int count, long tickCost, long renderCost, double span, Map<?,Long> stages) {
        if (time != 0 && now - time < 1_000_000_000L) return;
        long[] ids = threads.getAllThreadIds();
        long[] cpu = threads.getThreadCpuTime(ids);
        var groups = new TreeMap<String,Long>();
        for (int i=0; i<ids.length; i++) {
            if (cpu[i]<0) continue;
            Long last = previous.put(ids[i],cpu[i]);
            if (last == null || cpu[i] <= last) continue;
            var group = names.computeIfAbsent(ids[i], id -> {
                var info = threads.getThreadInfo(id,0);
                String name = info == null ? "" : info.getThreadName();
                if (name.startsWith("DH-Render Loader")) return "DH_render";
                if (name.startsWith("DH-World Gen")) return "DH_world";
                if (name.startsWith("DH-")) return "DH_other";
                if (name.contains("lywheel")) return "FLW";
                if (name.equals("Render thread")) return "render";
                if (name.equals("Server thread")) return "server";
                if (name.equals("CullThread")) return "cull";
                if (name.contains("Chunk Render")) return "sodium";
                return "other";
            });
            groups.merge(group,(cpu[i]-last)/1_000_000,Long::sum);
        }
        long gcNow = ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(b -> b.getCollectionTime()).sum();
        int n = Math.max(1,count-frames);
        var stageMicros = new TreeMap<String,Long>();
        stages.forEach((key,value) -> {
            long cost = value-oldStages.getOrDefault(key,0L);
            oldStages.put(key,value);
            if (cost/n > 500_000) stageMicros.put(key.toString().replace("minecraft:after_",""),cost/n/1000);
        });
        double load = os.getCpuLoad();
        if (time!=0) LogUtils.getLogger().info("FACTORY load fps={} system={} gcMs={} tickUsPerFrame={} renderUs={} gpuUs={} cpuMs={} stageUs={}",
            Math.round(n*1e9/(now-time)), Math.round(load*100),gcNow-gc,(tickCost-ticks)/n/1000,
            (renderCost-render)/n/1000,Math.round((span-gpu)*1000/n),groups,stageMicros);
        gc=gcNow; ticks=tickCost; render=renderCost; time=now; frames=count; gpu=span;
    }
}
