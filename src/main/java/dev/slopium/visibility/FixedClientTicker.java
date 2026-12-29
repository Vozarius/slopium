package dev.slopium.visibility;

import net.minecraft.world.level.block.entity.BlockEntity;

public interface FixedClientTicker {
    BlockEntity slopium$clientOwner();
    net.minecraft.core.BlockPos slopium$fixedPosition();

    // Only use the original accessor of the final field, never dynamic overrides.
    ClassValue<Boolean> VANILLA_POSITION = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("getBlockPos").getDeclaringClass()
                    == net.minecraft.world.level.block.entity.BlockEntity.class;
            } catch (ReflectiveOperationException | SecurityException ignored) {
                return false;
            }
        }
    };
}
