package bep.hax.mixin.meteor;

import bep.hax.util.PeekNavigationConfig;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.gui.screens.ContainerInventoryScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(
    value = {ContainerInventoryScreen.class},
    remap = false
)
public abstract class ContainerInventoryScreenMixin extends Screen {
    protected ContainerInventoryScreenMixin(Component title) {
        super(title);
    }

    public void onClose() {
        if (PeekNavigationConfig.isEnabled()) {
            Screen parent = PeekNavigationConfig.popScreen();
            if (parent != null) {
                PeekNavigationConfig.setNavigatingBack(true);
                MeteorClient.mc.gui.setScreen(parent);
                PeekNavigationConfig.setNavigatingBack(false);
                return;
            }
        }

        PeekNavigationConfig.clearStack();
        super.onClose();
    }
}
