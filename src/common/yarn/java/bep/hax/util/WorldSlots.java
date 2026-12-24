package bep.hax.util;

import bep.hax.managers.DeepSwapManager;
import java.util.function.Predicate;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;

// Hotbar slot lookup shared by the managed placement modules (AutoRegear, Miner).
public final class WorldSlots {
    private WorldSlots() {
    }

    /**
     * The pinned slot when its stack matches, else the first matching hotbar slot (restoring a deep
     * staged swap when it is that slot), else a deep-swap reach when allowed, else -1.
     */
    public static int managedSlot(Module owner, boolean deepManaged, ClientPlayerEntity player, int pinned, Predicate<ItemStack> match) {
        if (match.test(player.getInventory().getStack(pinned))) {
            return pinned;
        } else {
            DeepSwapManager deep = DeepSwapManager.getInstance();
            FindItemResult hotbar = InvUtils.findInHotbar(match);
            if (hotbar.found()) {
                if (hotbar.slot() == deep.stagedSlot(owner)) {
                    deep.scheduleRestore(owner, 20);
                }

                return hotbar.slot();
            } else {
                return !deepManaged ? -1 : deep.reach(owner, match, 35, 20, true);
            }
        }
    }
}
