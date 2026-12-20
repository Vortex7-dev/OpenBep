package bep.hax.util;

import java.util.function.IntPredicate;
import java.util.function.Predicate;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.player.ChestSwap;
import meteordevelopment.meteorclient.systems.modules.player.ChestSwap.Chestplate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;

public final class ChestPieces {
    private ChestPieces() {
    }

    public static boolean isGlider(ItemStack stack) {
        return stack.has(DataComponents.GLIDER);
    }

    public static boolean usableGlider(ItemStack stack) {
        return isGlider(stack) && !stack.nextDamageWillBreak();
    }

    public static boolean isChestEquippable(ItemStack stack) {
        Equippable equippable = (Equippable)stack.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.swappable() && equippable.slot() == EquipmentSlot.CHEST;
    }

    public static boolean isChestArmor(ItemStack stack) {
        return isChestEquippable(stack) && !isGlider(stack);
    }

    public static boolean isChestGlider(ItemStack stack) {
        return isGlider(stack) && isChestEquippable(stack);
    }

    public static boolean wearable(ItemStack stack) {
        return !ChestSwapReconciler.binding(stack) && !stack.nextDamageWillBreak();
    }

    public static int bestPiece(boolean glider, int from, int to, IntPredicate skip) {
        if (MeteorClient.mc.player == null) {
            return -1;
        } else {
            Inventory inventory = MeteorClient.mc.player.getInventory();
            Chestplate preference = preference();
            int best = -1;
            long bestRank = Long.MIN_VALUE;

            for (int slot = from; slot < to; slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (!skip.test(slot) && (glider ? isChestGlider(stack) : isChestArmor(stack)) && wearable(stack)) {
                    long rank = glider
                        ? remaining(stack)
                        : rank(preference, stack.is(Items.DIAMOND_CHESTPLATE), stack.is(Items.NETHERITE_CHESTPLATE), remaining(stack));
                    if (rank > bestRank) {
                        best = slot;
                        bestRank = rank;
                    }
                }
            }

            return best;
        }
    }

    static long rank(Chestplate preference, boolean diamond, boolean netherite, int remaining) {
        boolean preferred = switch (preference) {
            case Diamond, PreferDiamond -> diamond;
            case Netherite, PreferNetherite -> netherite;
            default -> throw new MatchException(null, null);
        };
        int tier = preferred ? 2 : (!diamond && !netherite ? 0 : 1);
        return (long)tier << 32 | Math.max(0, remaining);
    }

    public static boolean carriedAnywhere(Predicate<ItemStack> match) {
        if (MeteorClient.mc.player == null) {
            return false;
        } else {
            Inventory inventory = MeteorClient.mc.player.getInventory();

            for (int slot = 0; slot < 36; slot++) {
                if (match.test(inventory.getItem(slot))) {
                    return true;
                }
            }

            return match.test(MeteorClient.mc.player.getOffhandItem()) || match.test(MeteorClient.mc.player.containerMenu.getCarried());
        }
    }

    private static Chestplate preference() {
        ChestSwap swap = (ChestSwap)Modules.get().get(ChestSwap.class);
        Setting<?> setting = swap == null ? null : swap.settings.get("chestplate");
        return setting != null && setting.get() instanceof Chestplate preference ? preference : Chestplate.PreferNetherite;
    }

    private static int remaining(ItemStack stack) {
        return stack.getMaxDamage() - stack.getDamageValue();
    }
}
