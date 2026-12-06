package bep.hax.mixin;

import bep.hax.util.PeekNavigationConfig;
import meteordevelopment.meteorclient.gui.screens.ContainerInventoryScreen;
import meteordevelopment.meteorclient.utils.render.PeekScreen;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft 26.2 moved the active screen from {@code Minecraft} to {@link Gui}, so the
 * peek-navigation bookkeeping follows it there.
 */
@Mixin({Gui.class})
public abstract class GuiScreenNavigationMixin {
    @Shadow
    public abstract Screen screen();

    @Inject(
        method = {"setScreen"},
        at = {@At("HEAD")}
    )
    private void bephax$onSetScreen(@Nullable Screen screen, CallbackInfo ci) {
        if (screen == null) {
            PeekNavigationConfig.clearStack();
            return;
        }

        if (!PeekNavigationConfig.isNavigatingBack()
            && (screen instanceof PeekScreen || screen instanceof ContainerInventoryScreen)) {
            Screen current = this.screen();
            if (current != null && !(current instanceof PeekScreen) && !(current instanceof ContainerInventoryScreen)) {
                PeekNavigationConfig.pushScreen(current);
            }
        }
    }
}
