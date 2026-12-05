package bep.hax.mixin.meteor;

import bep.hax.util.PeekNavigationConfig;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.gui.screens.ContainerInventoryScreen;
import net.minecraft.text.Text;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(
    value = {ContainerInventoryScreen.class},
    remap = false
)
public abstract class ContainerInventoryScreenMixin extends Screen {
    protected ContainerInventoryScreenMixin(Text title) {
        super(title);
    }

    public void close() {
        if (PeekNavigationConfig.isEnabled()) {
            Screen parent = PeekNavigationConfig.popScreen();
            if (parent != null) {
                PeekNavigationConfig.setNavigatingBack(true);
                MeteorClient.mc.setScreen(parent);
                PeekNavigationConfig.setNavigatingBack(false);
                return;
            }
        }

        PeekNavigationConfig.clearStack();
        super.close();
    }
}
