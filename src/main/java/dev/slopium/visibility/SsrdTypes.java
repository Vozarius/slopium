package dev.slopium.visibility;

import java.util.Locale;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

/** The final result in SSRD 2.1.3 depends only on the namespace and runtime class.
 * Its reflection branches all return true after a positive type test. */
public final class SsrdTypes {
    private SsrdTypes() {}
    private static final Locale LOCALE=Locale.getDefault();
    private static final ClassValue<Boolean> classes=new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            return matches(type.getName().toLowerCase(LOCALE));
        }
    };
    static boolean matches(String name) {
        return name.contains("contraption") || name.contains("carriage") || name.contains("propeller")
            || name.contains("seat") || name.contains("hull") || name.contains("ship");
    }
    public static boolean test(Entity e) {
        return switch(EntityType.getKey(e.getType()).getNamespace()) {
            case "create","aeronautics","offroad","vs_eureka","valkyrienskies" -> true;
            default -> LOCALE==Locale.getDefault() ? classes.get(e.getClass()) : matches(e.getClass().getName().toLowerCase());
        };
    }
}
