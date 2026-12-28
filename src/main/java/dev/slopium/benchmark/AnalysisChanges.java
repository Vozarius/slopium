package dev.slopium.benchmark;

import com.google.gson.JsonObject;

/** Match TerrainBackend's compound exclusion without rebuilding for unrelated visibility toggles. */
public record AnalysisChanges(boolean terrain,boolean frameGeneration,boolean blockFilter) {
    private static boolean glassSections(JsonObject c) {
        return c.has("visibleSections") && c.get("visibleSections").getAsBoolean()
            && c.has("gpuGlassCulling") && c.get("gpuGlassCulling").getAsBoolean()
            && c.has("sectionsAnyBlock") && c.get("sectionsAnyBlock").getAsBoolean();
    }
    public static AnalysisChanges between(JsonObject a,JsonObject b){
        boolean terrain=glassSections(a)!=glassSections(b),fg=false,filter=false;
        for(var e:b.entrySet())if(!e.getValue().equals(a.get(e.getKey()))){
            var k=e.getKey();
            terrain|=k.equals("enabled")||k.equals("nvidiumTerrain")||k.equals("createLight")||k.equals("sableLight")
                ||k.equals("limitMeshWorkers");
            fg|=k.startsWith("frameGeneration");
            filter|=k.startsWith("processedBlock");
        }
        return new AnalysisChanges(terrain,fg,filter);
    }
}
