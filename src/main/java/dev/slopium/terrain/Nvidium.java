// Nvidium terrain source port and adaptations, LGPL-3.0. See THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain;
import dev.slopium.terrain.config.NvidiumConfig;
import org.slf4j.*;
/** Relocated Nvidium state; loader, hardware and fallback are managed by Slopium. */
public final class Nvidium {
    public static final String MOD_VERSION="Slopium source port of Nvidium 0.3.0";
    public static final Logger LOGGER=LoggerFactory.getLogger("Slopium NV terrain");
    public static final boolean IS_DEBUG=false;
    public static boolean IS_ENABLED;
    public static boolean SUPPORTS_PERSISTENT_SPARSE_ADDRESSABLE_BUFFER=false;
    public static final NvidiumConfig config=new NvidiumConfig();
}
