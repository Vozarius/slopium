package dev.slopium.factory;

import static org.lwjgl.opengl.GL33C.*;

/** Diagnostic client only. Never read a timestamp until the final one is available. */
public final class CityGpu {
    private static final int[] queries=new int[16*5];
    private static final long[] totals=new long[4];
    private static int oldest,issued,stage,samples;
    private static boolean active;
    private CityGpu() {}
    static void start(){
        if(queries[0]==0) glGenQueries(queries);
        java.util.Arrays.fill(totals,0);
        oldest=issued=samples=stage=0;
        active=true;
    }
    public static void point(int at){
        if(!active)return;
        if(at==0){
            stage=0;
            while(oldest<issued){
                int i=(oldest%16)*5;
                if(glGetQueryObjecti(queries[i+4],GL_QUERY_RESULT_AVAILABLE)==0)break;
                long begin=glGetQueryObjecti64(queries[i],GL_QUERY_RESULT);
                for(int j=0;j<4;j++){
                    long end=glGetQueryObjecti64(queries[i+j+1],GL_QUERY_RESULT);
                    totals[j]+=end-begin;begin=end;
                }
                oldest++; samples++;
            }
            if(issued-oldest==16)return;
        }
        // An empty manager exits before dispatch. Multiple solid groups share a pass.
        if(stage==3&&at==4)point(3);
        if(stage!=at)return;
        glQueryCounter(queries[(issued%16)*5+stage],GL_TIMESTAMP);
        if(++stage==5)issued++;
    }
    static void end(boolean last){
        active=false;
        com.mojang.logging.LogUtils.getLogger().info("CITY GPU samples={} upload/depth+cull/solid/OIT us={}",samples,
            java.util.Arrays.toString(java.util.Arrays.stream(totals).map(t->t/1000/Math.max(1,samples)).toArray()));
        if(last)glDeleteQueries(queries);
    }
}
