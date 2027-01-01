package dev.slopium.client;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LoopReportTest {
    private static void pair(LoopReport report,int id,boolean menu,int duration){
        report.accept("frame\t123\t"+id+"\t1000\t0\t0\t0\t"+menu+"\tfalse\ttrue");
        report.accept("loop\t"+id+"\t1\t"+duration+"\t-1\t500\t1000\t10000\t2000\t35000\t1000\t1000\t0\ttrue\t0\t1\t35\t20");
        report.accept("blockCost\t"+id+"\ttracks\tcreate:cogwheel\t20\t0\t0\t19");
    }
    @Test void frameMatchingUnitsAndCoverage(){
        var report=new LoopReport();
        pair(report,1,false,50006);
        pair(report,2,true,50000);
        pair(report,3,false,50007);
        report.accept("loop\t0");
        report.accept("gpuCalls\t1\t10\t8\t55\t1\t1\t22\t0\t0\t-1");
        var json=new Gson().toJsonTree(report.summary()).getAsJsonObject();
        assertEquals(1,json.get("unmatched").getAsInt());
        assertEquals(1,json.get("invalidActive").getAsInt());
        assertEquals(1,json.getAsJsonObject("focusedAtLeast50ms").get("count").getAsInt());
        assertEquals(0,json.getAsJsonObject("focused").get("cpuCount").getAsInt());
        assertEquals(19,json.getAsJsonObject("sampledBlocks").getAsJsonObject("tracks").getAsJsonObject("create:cogwheel").get("empty").getAsInt());
        assertEquals(2,json.getAsJsonArray("gpuMissedCalls").get(0).getAsInt());
    }
    @Test void counterUnavailableOrReset(){
        assertEquals(-1,FrameProbe.delta(-1,100));
        assertEquals(-1,FrameProbe.delta(500,200));
        assertEquals(0,FrameProbe.delta(100,100));
        assertEquals(12,FrameProbe.delta(100,112));
    }
}
