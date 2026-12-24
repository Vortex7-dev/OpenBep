package bep.hax.util;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.PiercingWeapon;

/**
 * The tail of a spear stab, after the STAB action and its attack bookkeeping. On 26.2 vanilla plays the
 * spear's sound and then swings the main hand, which sends the swing packet. The 26.3 target shadows this
 * file: 26.3 dropped the client swing packet, swings with the spear's own attack animation before the sound.
 */
final class SpearStabTail {
    private SpearStabTail() {
    }

    static void finish(LocalPlayer player, ItemStack stack) {
        PiercingWeapon weapon = stack.get(DataComponents.PIERCING_WEAPON);
        if (weapon != null) {
            weapon.makeSound(player);
        }

        player.swing(InteractionHand.MAIN_HAND);
    }
}
