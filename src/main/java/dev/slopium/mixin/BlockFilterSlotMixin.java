package dev.slopium.mixin;

import dev.slopium.visibility.FilterSlot;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Block.class)
public abstract class BlockFilterSlotMixin implements FilterSlot {
    @Unique private int slopium$slot;
    @Override public int slopium$filterSlot() { return slopium$slot; }
    @Override public void slopium$filterSlot(int slot) { slopium$slot=slot; }
}
