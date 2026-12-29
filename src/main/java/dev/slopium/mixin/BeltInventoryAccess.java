package dev.slopium.mixin;

import com.simibubi.create.content.kinetics.belt.transport.BeltInventory;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=BeltInventory.class,remap=false)
public interface BeltInventoryAccess {
    @Accessor("toInsert") List<?> slopium$pendingInsertion();
    @Accessor("toRemove") List<?> slopium$pendingRemoval();
}
