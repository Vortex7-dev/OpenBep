package bep.hax.util;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.PiercingWeapon;

/**
 * The tail of a spear stab on 26.3. 26.3 dropped the client swing packet: the swing carries the spear's own
 * attack animation and is local only, the server broadcasts the animation, and the spear's sound comes after.
 */
final class SpearStabTail {
    private SpearStabTail() {
    }

    static void finish(LocalPlayer player, ItemStack stack) {
        player.swing(InteractionHand.MAIN_HAND, stack.getAttackAnimation(), false);
        PiercingWeapon weapon = stack.get(DataComponents.PIERCING_WEAPON);
        if (weapon != null) {
            weapon.makeSound(player);
        }
    }
}
