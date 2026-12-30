package dev.slopium.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.Set;

import static java.lang.invoke.MethodType.methodType;

/** Link once, without putting optional types in any class descriptor. */
public final class EntityVisibility {
    private static final String ROOT = "dev.tr7zw.entityculling.";
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("Slopium");
    private static volatile Adapter adapter = discover();

    private EntityVisibility() {}

    private record Adapter(Class<?> type, MethodHandle instance, MethodHandle enabled,
                           MethodHandle config, MethodHandle skip, MethodHandle forced,
                           MethodHandle culled, MethodHandle exclusions, MethodHandle dynamic) {
        boolean hidden(Object owner, Object blockType) throws Throwable {
            if (!type.isInstance(owner) || !(boolean) enabled.invokeExact()) return false;
            Object mod = instance.invokeExact();
            if (mod == null) return false;
            Object options = config.invokeExact(mod);
            if (options == null || (boolean) skip.invokeExact(options) || (boolean) forced.invokeExact(owner)
                    || !(boolean) culled.invokeExact(owner)) return false;
            Set<?> excluded = (Set<?>) exclusions.invokeExact(mod);
            return excluded != null && !excluded.contains(blockType) && !(boolean) dynamic.invokeExact(mod, owner);
        }
    }

    private static Class<?> lookup(String type) throws ClassNotFoundException {
        return Class.forName(type, false, EntityVisibility.class.getClassLoader());
    }

    private static Adapter discover() {
        try {
            Class<?> base = lookup(ROOT + "EntityCullingModBase");
            Class<?> be = lookup("net.minecraft.world.level.block.entity.BlockEntity");
            Class<?> api;
            boolean modern;
            try {
                api = lookup(ROOT + "access.Cullable");
                modern = true;
            } catch (ClassNotFoundException legacy) {
                api = lookup(ROOT + "versionless.access.Cullable");
                modern = false;
            }
            if (!api.isInterface() || !api.isAssignableFrom(be)) return null;
            var l = MethodHandles.publicLookup();
            var config = base.getField("config");
            var test = methodType(boolean.class, Object.class);
            return new Adapter(api,
                l.findStaticGetter(base, "instance", base).asType(methodType(Object.class)),
                l.findStaticGetter(base, "enabled", boolean.class),
                l.unreflectGetter(config).asType(methodType(Object.class, Object.class)),
                l.findGetter(config.getType(), "skipBlockEntityCulling", boolean.class).asType(test),
                l.findVirtual(api, "isForcedVisible", methodType(boolean.class)).asType(test),
                l.findVirtual(api, "isCulled", methodType(boolean.class)).asType(test),
                l.findGetter(base, "blockEntityWhitelist", Set.class).asType(methodType(Set.class, Object.class)),
                l.findVirtual(base, modern ? "isBlockEntityDynamicWhitelisted" : "isDynamicWhitelisted",
                    methodType(boolean.class, modern ? api : be)).asType(methodType(boolean.class, Object.class, Object.class)));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
            LOG.warn("Incompatible Entity Culling API, leaving client ticks unchanged", unavailable);
            return null;
        }
    }

    public static boolean available() { return adapter != null; }
    public static String api() {
        Adapter a = adapter;
        return a == null ? "unsupported" : a.type.getName().substring(ROOT.length());
    }

    public static boolean hidden(Object owner, Object type) {
        Adapter a = adapter;
        if (a == null) return false;
        try {
            return a.hidden(owner, type);
        } catch (Throwable failure) {
            if (failure instanceof Error error && !(failure instanceof LinkageError)) throw error;
            adapter = null;
            LOG.warn("Entity Culling adapter disabled for this session", failure);
            return false;
        }
    }
}
