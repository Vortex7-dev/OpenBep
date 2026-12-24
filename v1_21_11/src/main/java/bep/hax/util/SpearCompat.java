package bep.hax.util;

import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import it.unimi.dsi.fastutil.objects.Object2IntMap.Entry;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.AttributeModifiersComponent;
import net.minecraft.component.type.PiercingWeaponComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * 1.21.11 implementation of the Lunge spear seam. Shadows the fallback in src/common/yarn on the 1.21.11
 * target only: the spear, its Lunge enchantment and the STAB action all arrived in this version.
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

        for (Entry<RegistryEntry<Enchantment>> entry : stack.getEnchantments().getEnchantmentEntries()) {
            if (entry.getKey().matchesKey(Enchantments.LUNGE)) {
                return entry.getIntValue();
            }
        }

        return 0;
    }

    public static int selectedSlot(ClientPlayerEntity player) {
        return ((PlayerInventoryAccessor)player.getInventory()).getSelectedSlot();
    }

    /** Vanilla's own charge gate for the spear in hand: PlayerEntity.isBelowMinimumAttackCharge(stack, 0). */
    public static boolean ready(ClientPlayerEntity player, ItemStack stack) {
        return !player.isBelowMinimumAttackCharge(stack, 0);
    }

    /**
     * The charge the spear would have in hand once swapped in. The local attack-speed attribute belongs to
     * the item being replaced, so the ticker is compared against the spear's own delay (base attack speed
     * plus the spear's main-hand modifiers), with the same arithmetic the server gate does.
     */
    public static boolean chargedForSwap(ClientPlayerEntity player, ItemStack stack) {
        float min = stack.getOrDefault(DataComponentTypes.MINIMUM_ATTACK_CHARGE, 0.0F);
        if (min <= 0.0F) {
            return true;
        }

        double speed = stack.getOrDefault(DataComponentTypes.ATTRIBUTE_MODIFIERS, AttributeModifiersComponent.DEFAULT)
            .applyOperations(EntityAttributes.ATTACK_SPEED, player.getAttributeBaseValue(EntityAttributes.ATTACK_SPEED), EquipmentSlot.MAINHAND);
        if (speed <= 0.0) {
            return false;
        }

        float delay = (float)(20.0 / speed);
        int ticks = ((VanillaCrystalAttack.LocalAttackState)player).bephax$getAttackTicks();
        return ticks / delay >= min;
    }

    /**
     * The stab and its side effects in the order vanilla sends them: the STAB action, the attack bookkeeping
     * and enchantment effects, the spear's sound, then the main-hand swing. syncSelectedSlot is left out:
     * SpearLunge tracks the slot on the wire itself, and a swap it sent is already on the wire.
     */
    public static void stab(ClientPlayerEntity player, ItemStack stack) {
        ClientPlayNetworkHandler connection = player.networkHandler;
        if (connection == null) {
            return;
        }

        connection.sendPacket(new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.STAB, BlockPos.ORIGIN, Direction.DOWN));
        player.beforePlayerAttack();
        player.useAttackEnchantmentEffects();
        PiercingWeaponComponent weapon = stack.get(DataComponentTypes.PIERCING_WEAPON);
        if (weapon != null) {
            weapon.playSound(player);
        }

        player.swingHand(Hand.MAIN_HAND);
    }
}
