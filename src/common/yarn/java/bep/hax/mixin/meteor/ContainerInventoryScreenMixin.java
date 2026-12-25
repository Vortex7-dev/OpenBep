package bep.hax.mixin.meteor;

import bep.hax.util.PeekClose;
import bep.hax.util.PeekNavigationConfig;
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
        if (PeekClose.goBack()) {
            return;
        }

        PeekNavigationConfig.clearStack();
        super.close();
    }
}
