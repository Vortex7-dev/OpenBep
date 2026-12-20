package bep.hax.managers;

import net.minecraft.item.ItemStack;
import net.minecraft.component.DataComponentTypes;

final class HeldItemIdentity {
    private HeldItemIdentity() {
    }

    static boolean matches(ItemStack acquired, ItemStack current) {
        return !acquired.isEmpty() && !current.isEmpty()
            ? ItemStack.shouldSkipHandAnimationOnSwap(acquired.copyWithCount(1), current.copyWithCount(1), component -> component == DataComponentTypes.DAMAGE)
            : acquired.isEmpty() && current.isEmpty();
    }
}
