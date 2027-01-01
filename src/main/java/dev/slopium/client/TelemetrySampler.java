package dev.slopium.client;

import java.lang.management.ManagementFactory;
import java.util.*;

/** Never writes thread names, method arguments, coordinates, server addresses or chat. */
final class TelemetrySampler {
    private final Thread client;
    private final Map<Long,Long> previous = new HashMap<>();
    private final Map<Long,String> names = new HashMap<>();
    private long time, gc, collections;
    TelemetrySampler(Thread client){this.client=client;}

    private static String group(String name) {
        if(name.startsWith("DH-Render Loader"))return "DH_render";
        if(name.startsWith("DH-World Gen"))return "DH_world";
        if(name.startsWith("DH-Update Propagat"))return "DH_propagation";
        if(name.startsWith("DH-Chunk Update"))return "DH_chunk_updates";
        if(name.startsWith("DH-ClientTick"))return "DH_client";
        if(name.startsWith("DH-Request Module") || name.startsWith("DH-DataSource Request"))return "DH_requests";
        if(name.startsWith("DH-"))return "DH_other";
        if(name.contains("lywheel"))return "flywheel";
        if(name.equals("Render thread"))return "render";
        if(name.equals("Server thread"))return "server";
        if(name.equals("CullThread"))return "cull";
        if(name.contains("Chunk Render"))return "sodium";
        if(name.contains("Sound"))return "audio";
        return "other";
    }

    String sample(long us, java.util.function.Consumer<String> sink) {
        try {
            var threads=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
            var os=ManagementFactory.getPlatformMXBean(com.sun.management.OperatingSystemMXBean.class);
            long[] ids=threads.getAllThreadIds();
            long[] cpu=threads.getThreadCpuTime(ids);
            var groups=new TreeMap<String,Long>();
            var hottest=new TreeMap<String,Long>();
            var costs=new HashMap<String,Long>();
            for(int i=0;i<ids.length;i++){
                if(cpu[i]<0)continue;
                Long last=previous.put(ids[i],cpu[i]);
                if(last==null || cpu[i]<=last)continue;
                String key=names.computeIfAbsent(ids[i],id->{
                    var info=threads.getThreadInfo(id,0);
                    return info==null?"other":group(info.getThreadName());
                });
                long elapsed=cpu[i]-last;
                groups.merge(key,elapsed,Long::sum);
                if(ids[i]!=client.threadId() && elapsed>costs.getOrDefault(key,10_000_000L)){
                    hottest.put(key,ids[i]);
                    costs.put(key,elapsed);
                }
            }
            // One bounded batch. This instant's stack is context, never attribution
            // of the preceding second's CPU delta to a single method.
            if(!hottest.isEmpty()){
                var keys=new ArrayList<>(hottest.keySet());
                var traces=threads.getThreadInfo(hottest.values().stream().mapToLong(Long::longValue).toArray(),24);
                for(int i=0;i<traces.length;i++){
                    var t=traces[i];
                    if(t==null)continue;
                    var key=keys.get(i);
                    var sample=new StringBuilder("worker\t").append(us).append('\t').append(key)
                        .append('\t').append(costs.get(key)/1000).append('\t').append(t.getThreadState());
                    for(var entry:t.getStackTrace())sample.append('\t').append(entry.getClassName()).append('.').append(entry.getMethodName());
                    sink.accept(sample.toString());
                }
            }
            if(previous.size()>16384){previous.clear();names.clear();}
            long ms=0,n=0;
            for(var bean:ManagementFactory.getGarbageCollectorMXBeans()){
                ms+=Math.max(0,bean.getCollectionTime());n+=Math.max(0,bean.getCollectionCount());
            }
            var line=new StringBuilder("cpu\t").append(us).append('\t').append(time==0?0:(us-time)/1000)
                .append('\t').append(Math.round(os.getCpuLoad()*100)).append('\t').append(Math.round(os.getProcessCpuLoad()*100))
                .append('\t').append(ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed())
                .append('\t').append(time==0?0:ms-gc).append('\t').append(time==0?0:n-collections);
            groups.forEach((key,value)->line.append('\t').append(key).append('=').append(value/1000000));
            time=us;gc=ms;collections=n;
            return line.toString();
        } catch(RuntimeException|LinkageError unavailable){return "cpu_unavailable\t"+us;}
    }

    String stack(long us) {
        var line=new StringBuilder("stack\t").append(us).append('\t').append(client.getState());
        try {
            var trace=client.getStackTrace();
            for(int i=0;i<Math.min(trace.length,48);i++)
                line.append('\t').append(trace[i].getClassName()).append('.').append(trace[i].getMethodName());
        } catch(SecurityException ignored){}
        return line.toString();
    }
}
