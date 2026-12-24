package bep.hax.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.screen.AbstractFurnaceScreenHandler;
import net.minecraft.screen.Generic3x3ContainerScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.HopperScreenHandler;
import net.minecraft.screen.HorseScreenHandler;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;

// The container handlers ItemSearchBar and LoreLocator read: the player's own inventory when
// own-inventory is on, and the plain container screens. Any other screen or handler is ignored.
public final class ScreenHandlerGuard {
    private ScreenHandlerGuard() {
    }

    public static boolean shouldIgnore(MinecraftClient mc, ClientPlayerEntity player, boolean ownInventory) {
        if (mc.currentScreen == null) {
            return true;
        } else if (player.currentScreenHandler == null) {
            return true;
        } else {
            ScreenHandler handler = player.currentScreenHandler;
            return handler instanceof PlayerScreenHandler
                ? !ownInventory
                : !(handler instanceof AbstractFurnaceScreenHandler)
                    && !(handler instanceof GenericContainerScreenHandler)
                    && !(handler instanceof Generic3x3ContainerScreenHandler)
                    && !(handler instanceof ShulkerBoxScreenHandler)
                    && !(handler instanceof HopperScreenHandler)
                    && !(handler instanceof HorseScreenHandler);
        }
    }
}
