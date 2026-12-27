// Ported from Nvidium 0.3.0, Copyright cortex, LGPL-3.0-only. See THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain.api0;
import dev.slopium.terrain.TerrainBackend;

import dev.slopium.terrain.Nvidium;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import org.joml.Matrix4fc;
import org.joml.Matrix4x3fc;

public class NvidiumAPI {
    private final String modName;
    public NvidiumAPI(String modName) {
        this.modName = modName;
    }

    /***
     * Forces a render section to not render, guarantees the section will stay hidden until it is marked as visible
     * @param x sectionX pos
     * @param y sectionY pos
     * @param z sectionZ pos
     */
    public void hideSection(int x, int y, int z) {
        if (Nvidium.IS_ENABLED) {
            var renderer = TerrainBackend.renderer();
            if (renderer != null) {
                renderer.getSectionManager().setHideBit(x, y, z, true);
            }
        }
    }

    /***
     * Unhides a render section if it was previously hidden
     * @param x sectionX pos
     * @param y sectionY pos
     * @param z sectionZ pos
     */
    public void showSection(int x, int y, int z) {
        if (Nvidium.IS_ENABLED) {
            var renderer = TerrainBackend.renderer();
            if (renderer != null) {
                renderer.getSectionManager().setHideBit(x, y, z, false);
            }
        }
    }

    /***
     * Assigns a specified region to the supplied transformation id
     * @param id id to set the region too (all regions have the default id of 0)
     * @param x region X pos
     * @param y region Y pos
     * @param z region Z pos
     */
    public void setRegionTransformId(int id, int x, int y, int z) {
        if (Nvidium.IS_ENABLED) {
            var renderer = TerrainBackend.renderer();
            if (renderer != null) {
                renderer.getSectionManager().getRegionManager().setRegionTransformId(x, y, z, id);
            }
        }
    }

    /***
     * Sets the transform for the supplied id
     * @param id The id to set the transform of
     * @param transform The transform to set it too
     */
    public void setTransformation(int id, Matrix4fc transform) {
        if (Nvidium.IS_ENABLED) {
            var renderer = TerrainBackend.renderer();
            if (renderer != null) {
                renderer.setTransformation(id, transform);
            }
        }
    }

    /***
     * Sets the origin point of the transformation id, this is in chunk coordinates.
     * @param id The id to set the origin of
     * @param x Chunk coord x
     * @param y Chunk coord y
     * @param z Chunk coord z
     */
    public void setOrigin(int id, int x, int y, int z) {
        if (Nvidium.IS_ENABLED) {
            var renderer = TerrainBackend.renderer();
            if (renderer != null) {
                renderer.setOrigin(id, x, y, z);
            }
        }
    }

}
