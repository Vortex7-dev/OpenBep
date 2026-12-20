package bep.hax.managers;

import net.minecraft.item.ItemStack;

final class HeldItemIdentity {
    private HeldItemIdentity() {
    }

    static boolean matches(ItemStack acquired, ItemStack current) {
        // 1.21.8 has no shouldSkipHandAnimationOnSwap: same item and count, durability ignored.
        return !acquired.isEmpty() && !current.isEmpty()
            ? ItemStack.areItemsEqual(acquired.copyWithCount(1), current.copyWithCount(1)) && acquired.getCount() == current.getCount()
            : acquired.isEmpty() && current.isEmpty();
    }
}
