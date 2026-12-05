package bep.hax.modules;

import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.ChestSwapGlide;
import meteordevelopment.meteorclient.MeteorClient;

final class EquipmentInventorySwap {
    private EquipmentInventorySwap() {
    }

    static boolean available(Object owner, int slot) {
        if (MeteorClient.mc.player == null) {
            return false;
        } else {
            SwapManager swap = SwapManager.getInstance();
            return slotAvailable(
                slot,
                ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot(),
                swap.getServerSlot(),
                swap.referenceSlot(),
                DeepSwapManager.getInstance().isReservedByOther(owner, slot) || slot == ChestSwapGlide.reservedPairSlot()
            );
        }
    }

    static boolean slotAvailable(int slot, int selected, int server, int reference, boolean reserved) {
        return slot >= 0 && slot < 9 && slot != selected && slot != server && slot != reference && !reserved;
    }
}
