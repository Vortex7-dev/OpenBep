package bep.hax.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * 26.x implementation of the Lunge spear seam. The part that differs between 26.2 and 26.3 (the swing and
 * the sound at the end of the stab) lives in SpearStabTail, which the 26.3 target shadows.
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

    /** Vanilla's own charge gate for the spear in hand: Player.cannotAttackWithItem(stack, 0). */
    public static boolean ready(LocalPlayer player, ItemStack stack) {
        return !player.cannotAttackWithItem(stack, 0);
    }

    /** Ticks the server gives a STAB as grace on top of its attack ticker. */
    private static final int SERVER_GRACE = 5;
    /** Ticks the server ticker can trail the local one: the slot swap and its restore reset it after the stab. */
    private static final int SERVER_LEAD = 3;

    /** Attack-speed delay (ticks) of a stack in the main hand: base speed plus its main-hand modifiers. */
    private static float attackDelay(LocalPlayer player, ItemStack stack) {
        double speed = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
            .compute(Attributes.ATTACK_SPEED, player.getAttributeBaseValue(Attributes.ATTACK_SPEED), EquipmentSlot.MAINHAND);
        return speed <= 0.0 ? 0.0F : (float)(20.0 / speed);
    }

    /**
     * The charge the spear would have in hand once swapped in, checked the way the server checks the STAB:
     * against the spear's own delay and against the delay of the item the server still holds on the swap
     * tick (its equipment attributes update in the player tick, after the slot packet), with its five tick
     * grace and a margin for the ticker its swap and restore reset.
     */
    public static boolean chargedForSwap(LocalPlayer player, ItemStack stack, ItemStack held) {
        float min = stack.getOrDefault(DataComponents.MINIMUM_ATTACK_CHARGE, 0.0F);
        if (min <= 0.0F) {
            return true;
        }

        float delay = attackDelay(player, stack);
        float heldDelay = attackDelay(player, held);
        if (delay <= 0.0F || heldDelay <= 0.0F) {
            return false;
        }

        int ticks = ((VanillaCrystalAttack.LocalAttackState)player).bephax$getAttackTicks();
        if (ticks / delay < min) {
            return false;
        }

        int serverTicks = Math.max(0, ticks - SERVER_LEAD);
        return (float)(serverTicks + SERVER_GRACE) / heldDelay >= min;
    }

    /**
     * The stab and its side effects in the order vanilla sends them: the STAB action, the attack bookkeeping,
     * then SpearStabTail (the swing and the spear's sound). ensureHasSentCarriedItem is left out:
     * SpearLunge holds the server slot from InventoryManager, and a swap it made is already on the wire.
     */
    public static void stab(LocalPlayer player, ItemStack stack) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return;
        }

        connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STAB, BlockPos.ZERO, Direction.DOWN));
        player.onAttack();
        player.postPiercingAttack();
        SpearStabTail.finish(player, stack);
    }
}
