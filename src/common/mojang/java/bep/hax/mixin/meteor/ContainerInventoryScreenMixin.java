package bep.hax.mixin.meteor;

import bep.hax.util.PeekClose;
import bep.hax.util.PeekNavigationConfig;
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
        if (PeekClose.goBack()) {
            return;
        }

        PeekNavigationConfig.clearStack();
        super.onClose();
    }
}
