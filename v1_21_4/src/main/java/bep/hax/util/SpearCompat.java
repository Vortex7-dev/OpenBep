package bep.hax.util;

import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;

/**
 * Version seam for the Lunge spear on 1.21.4. 1.21.4, 1.21.5 and 1.21.8 have no spear and no Lunge
 * enchantment: this fallback answers that nothing is available, so the module is not registered there.
 * 1.21.4 shadows the common yarn fallback only because its selected hotbar slot is a plain public field
 * while 1.21.5 and 1.21.8 read it through the inventory accessor. The 1.21.11 target shadows this seam with
 * the real implementation.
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

    public static int selectedSlot(ClientPlayerEntity player) {
        return player.getInventory().selectedSlot;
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
