package dev.slopium.visibility;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FixedClientTickerTest {
    abstract static class Vanilla extends BlockEntity {
        Vanilla() { super(null, BlockPos.ZERO, null); }
    }

    abstract static class Moving extends Vanilla {
        @Override public BlockPos getBlockPos() { return BlockPos.ZERO; }
    }

    @Test void onlyInheritedVanillaAccessorCanBeCached() {
        assertTrue(FixedClientTicker.VANILLA_POSITION.get(Vanilla.class));
        assertFalse(FixedClientTicker.VANILLA_POSITION.get(Moving.class));
        assertFalse(FixedClientTicker.VANILLA_POSITION.get(Object.class));
    }
}
