package bep.hax.util;

import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;

/**
 * Version seam for the Lunge spear. 1.21.4, 1.21.5 and 1.21.8 have no spear and no Lunge enchantment: this
 * fallback compiles on those targets and answers that nothing is available, so the module is not registered
 * there. The 1.21.11 target shadows this file with the real implementation.
 */
public final class SpearCompat {
    private SpearCompat() {
    }

    public static boolean available() {
        return false;
    }

    public static int lungeLevel(ItemStack stack) {
        return 0;
    }

    /** 1.21.5 and 1.21.8 read the selected hotbar slot through the inventory accessor; 1.21.4 shadows this file. */
    public static int selectedSlot(ClientPlayerEntity player) {
        return ((PlayerInventoryAccessor)player.getInventory()).getSelectedSlot();
    }

    public static boolean ready(ClientPlayerEntity player, ItemStack stack) {
        return false;
    }

    public static boolean chargedForSwap(ClientPlayerEntity player, ItemStack stack) {
        return false;
    }

    public static void stab(ClientPlayerEntity player, ItemStack stack) {
    }
}
