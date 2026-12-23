package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import meteordevelopment.meteorclient.systems.hud.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    value = {Hud.class},
    remap = false
)
public abstract class HudMixin {
    public HudMixin() {
    }

    @ModifyReturnValue(
        method = {"hasCustomFont"},
        at = {@At("RETURN")}
    )
    private boolean bephax$vanillaForCjk(boolean customFont) {
        return customFont && !Lang.vanillaFont();
    }
}
