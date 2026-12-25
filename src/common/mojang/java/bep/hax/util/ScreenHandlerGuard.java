package bep.hax.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.HorseInventoryMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;

// The container handlers ItemSearchBar and LoreLocator read: the player's own inventory when
// own-inventory is on, and the plain container screens. Any other screen or handler is ignored.
public final class ScreenHandlerGuard {
    private ScreenHandlerGuard() {
    }

    public static boolean shouldIgnore(Minecraft mc, LocalPlayer player, boolean ownInventory) {
        if (mc.gui.screen() == null) {
            return true;
        } else if (player.containerMenu == null) {
            return true;
        } else {
            AbstractContainerMenu handler = player.containerMenu;
            return handler instanceof InventoryMenu
                ? !ownInventory
                : !(handler instanceof AbstractFurnaceMenu)
                    && !(handler instanceof ChestMenu)
                    && !(handler instanceof DispenserMenu)
                    && !(handler instanceof ShulkerBoxMenu)
                    && !(handler instanceof HopperMenu)
                    && !(handler instanceof HorseInventoryMenu);
        }
    }
}
