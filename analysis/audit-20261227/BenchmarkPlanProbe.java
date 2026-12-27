import com.google.gson.JsonObject;
import dev.slopium.benchmark.AnalysisChanges;
import dev.slopium.benchmark.BenchmarkPlan;

/** Reproduces audit findings in plan generation, without starting Minecraft. */
public final class BenchmarkPlanProbe {
    private static BenchmarkPlan.Trial trial(JsonObject saved, String id) {
        return BenchmarkPlan.build(saved, false).stream().filter(t -> t.id().equals(id))
            .findFirst().orElseThrow(() -> new IllegalStateException("Missing trial: " + id));
    }

    public static void main(String[] args) {
        var saved = new JsonObject();
        saved.addProperty("enabled", true);
        saved.addProperty("nvidiumTerrain", true);
        saved.addProperty("visibleSections", false);
        saved.addProperty("gpuGlassCulling", false);
        saved.addProperty("sectionsAnyBlock", false);
        saved.addProperty("freezeCreateClientTicks", true);
        saved.addProperty("occludeCreateTicks", false);
        saved.addProperty("distanceCreateTicks", false);
        saved.addProperty("throttleHiddenCreate", false);
        saved.addProperty("frameGenerationLowLatency", true);
        saved.addProperty("frameGenerationMode", "OFF");

        var base = BenchmarkPlan.reference(saved);
        var sections = trial(saved, "sections=any").settings();
        var ticks = trial(saved, "occludeCreateTicks=true").settings();
        var fsr = trial(saved, "FG=FSR/parallel=true").settings();
        System.out.printf("sections=any: visibility=%s, any=%s, gpu=%s, terrain refresh=%s%n",
            sections.get("visibleSections"), sections.get("sectionsAnyBlock"),
            sections.get("gpuGlassCulling"), AnalysisChanges.between(base, sections).terrain());
        System.out.printf("occludeCreateTicks=true: freeze=%s, occlusion=%s%n",
            ticks.get("freezeCreateClientTicks"), ticks.get("occludeCreateTicks"));
        System.out.printf("FG=FSR/parallel=true: low latency=%s%n",
            fsr.get("frameGenerationLowLatency"));
    }
}
