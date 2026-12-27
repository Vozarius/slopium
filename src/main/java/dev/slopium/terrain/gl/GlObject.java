// Ported from Nvidium 0.3.0, Copyright cortex, LGPL-3.0-only. See THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain.gl;

public abstract class GlObject extends TrackedObject implements IResource {
    protected final int id;

    protected GlObject(int id) {
        this.id = id;
        InitScope.track(this);
    }

    public int getId() {
        return id;
    }
}
