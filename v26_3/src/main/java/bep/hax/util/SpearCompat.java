package bep.hax.util;

import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * 26.3 implementation of the Lunge spear seam. 26.3 dropped the client swing packet and the swing carries
 * the spear's own attack animation, which the server broadcasts back: the stab mimics 26.3 piercingAttack,
 * swing before the sound and no swing packet on the wire.
 */
public final class SpearCompat {
    private SpearCompat() {
    }

    public static boolean available() {
        return true;
    }

    public static int lungeLevel(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }

        for (Holder<Enchantment> holder : stack.getEnchantments().keySet()) {
            if (holder.is(Enchantments.LUNGE)) {
                return stack.getEnchantments().getLevel(holder);
            }
        }

        return 0;
    }

    public static int selectedSlot(LocalPlayer player) {
        return ((PlayerInventoryAccessor)player.getInventory()).getSelectedSlot();
    }

    /** Vanilla's own charge gate for the spear in hand: Player.cannotAttackWithItem(stack, 0). */
    public static boolean ready(LocalPlayer player, ItemStack stack) {
        return !player.cannotAttackWithItem(stack, 0);
    }

    /**
     * The charge the spear would have in hand once swapped in. The local attack-speed attribute belongs to
     * the item being replaced, so the ticker is compared against the spear's own delay (base attack speed
     * plus the spear's main-hand modifiers), with the same arithmetic the server gate does.
     */
    public static boolean chargedForSwap(LocalPlayer player, ItemStack stack) {
        float min = stack.getOrDefault(DataComponents.MINIMUM_ATTACK_CHARGE, 0.0F);
        if (min <= 0.0F) {
            return true;
        }

        double speed = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
            .compute(Attributes.ATTACK_SPEED, player.getAttributeBaseValue(Attributes.ATTACK_SPEED), EquipmentSlot.MAINHAND);
        if (speed <= 0.0) {
            return false;
        }

        float delay = (float)(20.0 / speed);
        int ticks = ((VanillaCrystalAttack.LocalAttackState)player).bephax$getAttackTicks();
        return ticks / delay >= min;
    }

    /**
     * The stab and its side effects in the order 26.3 piercingAttack sends them: the STAB action, the attack
     * bookkeeping, the spear's own swing animation (local only, no packet), then the spear's sound.
     * ensureHasSentCarriedItem is left out: SpearLunge tracks the slot on the wire itself, and a swap it
     * sent is already on the wire.
     */
    public static void stab(LocalPlayer player, ItemStack stack) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return;
        }

        connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STAB, BlockPos.ZERO, Direction.DOWN));
        player.onAttack();
        player.postPiercingAttack();
        player.swing(InteractionHand.MAIN_HAND, stack.getAttackAnimation(), false);
        PiercingWeapon weapon = stack.get(DataComponents.PIERCING_WEAPON);
        if (weapon != null) {
            weapon.makeSound(player);
        }
    }
}
