// Nvidium terrain source port and adaptations, LGPL-3.0. See THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain.config;
public final class NvidiumConfig {
    public int extra_rd=0;
    public boolean enable_temporal_coherence=true;
    public int max_geometry_memory=512;
    public boolean automatic_memory=false;
    public int region_keep_distance=32;
    public boolean render_fog=true;
    public TranslucencySortingLevel translucency_sorting_level=TranslucencySortingLevel.QUADS;
    public StatisticsLoggingLevel statistics_level=StatisticsLoggingLevel.NONE;
}
