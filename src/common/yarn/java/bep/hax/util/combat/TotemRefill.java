package bep.hax.util.combat;

import net.minecraft.entity.player.PlayerInventory;

public final class TotemRefill {
    private TotemRefill() {
    }

    public static int sourceRank(int slot, int heldSlot, int selectedSlot, boolean reserved) {
        if (slot == heldSlot) {
            return 4;
        } else if (slot == selectedSlot) {
            return 3;
        } else if (reserved) {
            return 2;
        } else {
            return PlayerInventory.isValidHotbarIndex(slot) ? 1 : 0;
        }
    }
}
