package bep.hax.managers;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;

final class HeldItemIdentity {
    private HeldItemIdentity() {
    }

    static boolean matches(ItemStack acquired, ItemStack current) {
        return !acquired.isEmpty() && !current.isEmpty()
            ? ItemStack.matchesIgnoringComponents(acquired.copyWithCount(1), current.copyWithCount(1), component -> component == DataComponents.DAMAGE)
            : acquired.isEmpty() && current.isEmpty();
    }
}
