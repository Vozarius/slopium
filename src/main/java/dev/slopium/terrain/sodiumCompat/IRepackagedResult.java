// Ported from Nvidium 0.3.0, Copyright cortex, LGPL-3.0-only. See THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain.sodiumCompat;

public interface IRepackagedResult {
    RepackagedSectionOutput getOutput();
    void set(RepackagedSectionOutput output);
}
