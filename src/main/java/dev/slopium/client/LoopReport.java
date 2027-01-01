package dev.slopium.client;

import java.util.*;

/** Writer-only reductions. The client never waits for a report or GPU result. */
final class LoopReport {
    private static final String[] PHASES={"tasks","tick","pre","draw","post","present","tail"};
    private final Group active=new Group(),slow=new Group(),detailed=new Group(),plain=new Group();
    private final Map<String,Map<String,Cost>> blocks=new TreeMap<>();
    private long frame=-1,matched,lastDetail=-1,unmatched,bad,stackUs,stackCount,stackMax;
    private boolean focused;
    private final long[] missed=new long[3];
    private final long[] observed=new long[3];

    private static final class Cost {
        long calls,ns,maxNs,empty;
        int loops;
        void add(String[] r){
            calls+=Long.parseLong(r[4]);ns+=Long.parseLong(r[5]);
            maxNs=Math.max(maxNs,Long.parseLong(r[6]));empty+=Long.parseLong(r[7]);loops++;
        }
    }
    private static final class Group {
        long count,totalUs,tracksUs,tracksEvents,refreshes,cpuUs,cpuCount,bytes,allocationCount;
        final Map<String,Long> wallUs=new LinkedHashMap<>();
        void add(String[] r){
            count++;
            totalUs+=Long.parseLong(r[3]);
            long cpu=Long.parseLong(r[4]),allocated=Long.parseLong(r[5]);
            if(cpu>=0){cpuUs+=cpu;cpuCount++;}
            if(allocated>=0){bytes+=allocated;allocationCount++;}
            for(int i=0;i<PHASES.length;i++)wallUs.merge(PHASES[i],Long.parseLong(r[6+i]),Long::sum);
            tracksEvents+=Long.parseLong(r[15]);
            tracksUs+=Long.parseLong(r[16]);
            refreshes+=Long.parseLong(r[17]);
        }
    }
    void stack(long us){stackCount++;stackUs+=us;stackMax=Math.max(stackMax,us);}
    void accept(String value){
        if(value.startsWith("frame\t")){
            var f=value.split("\t",11);
            frame=Long.parseLong(f[2]);
            focused=f[7].equals("false") && f[8].equals("false") && f[9].equals("true") && Long.parseLong(f[3])>0;
        }else if(value.startsWith("loop\t")){
            var r=value.split("\t");
            lastDetail=-1;
            long id=Long.parseLong(r[1]);
            if(id<=0 || id!=frame){unmatched++;return;}
            matched++;
            if(!focused)return;
            long sum=0;
            for(int i=6;i<=12;i++)sum+=Long.parseLong(r[i]);
            long duration=Long.parseLong(r[3]);
            if(duration<sum || duration-sum>6 || !r[14].equals("0")){bad++;return;}
            active.add(r);
            if(duration>=50000)slow.add(r);
            if(r[13].equals("true")){detailed.add(r);lastDetail=id;}
            else plain.add(r);
        }else if(value.startsWith("blockCost\t")){
            var r=value.split("\t");
            if(lastDetail>0 && Long.parseLong(r[1])==lastDetail)
                blocks.computeIfAbsent(r[2],k->new TreeMap<>()).computeIfAbsent(r[3],k->new Cost()).add(r);
        }else if(value.startsWith("gpuCalls\t")){
            var r=value.split("\t");
            for(int i=0;i<3;i++){
                long n=Long.parseLong(r[3+i*3]);
                observed[i]+=n;
                missed[i]+=Long.parseLong(r[2+i*3])-n;
            }
        }
    }
    Map<String,Object> summary(){
        var result=new LinkedHashMap<String,Object>();
        result.put("matched",matched);result.put("unmatched",unmatched);result.put("invalidActive",bad);
        result.put("focused",active);result.put("focusedAtLeast50ms",slow);
        result.put("sampled",detailed);result.put("unsampled",plain);
        result.put("sampledBlocks",blocks);
        result.put("stackCaptures",stackCount);result.put("stackTotalUs",stackUs);result.put("stackMaxUs",stackMax);
        result.put("gpuMeasuredCalls",observed);result.put("gpuMissedCalls",missed);
        result.put("notes",List.of("Sums, not rates. Loop ends at runTick return. Only focused non-menu frames with a previous interval.",
            "Only wallUs phases partition totalUs. Tracks is inclusive. Zero tracksEvents means no timing evidence.",
            "Block tick and Sodium dispatch times in ns are sampled. Tracks rows count and time refresh by owner, not distinct blocks. Event timing may overlap.",
            "GPU coverage for collected frames including menus: Sodium solid, Flywheel, DH. GPU spans include idle.",
            "CPU time has OS granularity. Compare sums. Samples are wall-clock stacks, not mod CPU percentages."));
        return result;
    }
}
