package bep.hax.util;

import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.client.gui.screens.Screen;

// Close path shared by the peek screens (PeekScreenMixin, ContainerInventoryScreenMixin): when
// the peek navigation stack has a parent, closing goes back to it instead of closing the screen.
public final class PeekClose {
    private PeekClose() {
    }

    public static boolean goBack() {
        if (!PeekNavigationConfig.isEnabled()) {
            return false;
        }

        Screen parent = PeekNavigationConfig.popScreen();
        if (parent == null) {
            return false;
        }

        PeekNavigationConfig.setNavigatingBack(true);
        MeteorClient.mc.gui.setScreen(parent);
        PeekNavigationConfig.setNavigatingBack(false);
        return true;
    }
}
