package dev.slopium.compat;

/** No loader or game types here. This policy runs before Mixin loads its targets. */
public final class IntegrationPolicy {
    private IntegrationPolicy() {}

    public enum Terrain { OFF, WALL_AND_RECORDS, WALL_AND_MESH }

    public static Terrain terrain(String version) {
        if ("3.3.3".equals(version)) return Terrain.WALL_AND_MESH;
        // 3.5 uses indexed texture records, not the 16-byte vertex layout.
        if ("3.5.0".equals(version)) return Terrain.WALL_AND_RECORDS;
        return Terrain.OFF;
    }

    /** These adapters access internals, so an unknown version uses the original mod. */
    public enum Module {
        BOBS("bits_n_bobs", "2.3.5"),
        TRACKS("bits_n_tracks", "3.2.0"),
        SSRD("ssrd", "2.1.3"),
        SABLE_COLUMNS("sable", "2.0.5", "2.0.7"),
        WORLD_MAP("xaeroworldmap", "1.46.0", "1.47.0"),
        LIGHTS("sodiumdynamiclights", "1.0.9"),
        CREATE_LIGHTS("createdynlight", "2.0.1", "2.3.1-sodium-sable"),
        SPARK("spark", "1.10.124");

        public final String id;
        private final java.util.Set<String> versions;
        Module(String id, String... versions) {
            this.id = id;
            this.versions = java.util.Set.of(versions);
        }
        public boolean accepts(String version) { return version != null && versions.contains(version); }
    }

    public static boolean snapshot(String version) {
        // Only this release publishes an immutable Map from clientTick slot 6.
        return "1.10.5".equals(version);
    }
}
