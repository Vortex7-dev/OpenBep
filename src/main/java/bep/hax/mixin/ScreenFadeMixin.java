package bep.hax.mixin;

import bep.hax.util.InventoryTweaksConfigHolder;
import bep.hax.util.ScreenFade;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Screen.class})
public abstract class ScreenFadeMixin {
    public ScreenFadeMixin() {
    }

    @Inject(
        method = {"renderWithTooltip"},
        at = {@At("HEAD")}
    )
    private void bephax$fadeBegin(CallbackInfo ci) {
        if ((Object)this instanceof HandledScreen) {
            if (InventoryTweaksConfigHolder.isFadeActive()) {
                InventoryTweaksConfigHolder.updateFade(true);
                float a = InventoryTweaksConfigHolder.getFadeAlpha();
                if (!(a >= 0.999F)) {
                    ScreenFade.begin(a);
                }
            }
        }
    }

    @Inject(
        method = {"renderWithTooltip"},
        at = {@At("RETURN")}
    )
    private void bephax$fadeEnd(CallbackInfo ci) {
        ScreenFade.end();
    }
}
