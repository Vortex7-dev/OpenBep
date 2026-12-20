package bep.hax.mixin.accessor;

import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.util.collection.DefaultedList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({PlayerInventory.class})
public interface PlayerInventoryAccessor {
    // 1.21.4: selectedSlot is a plain public field, read through the interface accessor above.
    @Accessor("main")
    DefaultedList<ItemStack> getMain();
}
