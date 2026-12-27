// Ported from Nvidium 0.3.0, Copyright cortex, LGPL-3.0-only. See THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain.gl.buffers;

import dev.slopium.terrain.gl.IResource;

public interface Buffer extends IResource {
    int getId();
    long getSize();
}
