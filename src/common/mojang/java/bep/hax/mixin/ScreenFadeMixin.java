package bep.hax.mixin;

import bep.hax.util.InventoryTweaksConfigHolder;
import bep.hax.util.ScreenFade;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Screen.class})
public abstract class ScreenFadeMixin {
    public ScreenFadeMixin() {
    }

    @Inject(
        method = {"extractRenderStateWithTooltipAndSubtitles"},
        at = {@At("HEAD")}
    )
    private void bephax$fadeBegin(CallbackInfo ci) {
        if ((Object)this instanceof AbstractContainerScreen) {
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
        method = {"extractRenderStateWithTooltipAndSubtitles"},
        at = {@At("RETURN")}
    )
    private void bephax$fadeEnd(CallbackInfo ci) {
        ScreenFade.end();
    }
}
