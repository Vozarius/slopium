package dev.slopium.compat;

import dev.slopium.client.Slopium;
import java.lang.reflect.Method;

/** Shared by the DH and presentation paths. Recheck packs after every reload. */
public final class ShaderGuard {
    private ShaderGuard() {}
    private static Object iris;
    private static Method pack, shadow;
    private static boolean unsupported;
    static {
        unsupported=Slopium.loaded("oculus") || Slopium.loaded("immersive_portals");
        if(Slopium.loaded("iris")) try {
            var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            iris=api.getMethod("getInstance").invoke(null);
            pack=api.getMethod("isShaderPackInUse");
            shadow=api.getMethod("isRenderingShadowPass");
            if(iris==null) unsupported=true;
        } catch(ReflectiveOperationException | LinkageError failure) { unsupported=true; }
    }
    public static boolean safe() {
        if(unsupported) return false;
        try { return iris==null || !(boolean)pack.invoke(iris) && !(boolean)shadow.invoke(iris); }
        catch(ReflectiveOperationException | LinkageError failure) { unsupported=true; return false; }
    }
}
