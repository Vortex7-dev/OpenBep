package bep.hax.managers;

import net.minecraft.item.ItemStack;
import bep.hax.util.BepCompat;

final class HeldItemIdentity {
    private HeldItemIdentity() {
    }

    static boolean matches(ItemStack acquired, ItemStack current) {
        return !acquired.isEmpty() && !current.isEmpty()
            ? BepCompat.skipsHandAnimation(acquired, current)
            : acquired.isEmpty() && current.isEmpty();
    }
}
