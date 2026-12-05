package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    value = {WButton.class},
    remap = false
)
public abstract class WButtonMixin {
    public WButtonMixin() {
    }

    @ModifyExpressionValue(
        method = {"onCalculateSize"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/gui/widgets/pressable/WButton;getText()Ljava/lang/String;"
        )}
    )
    private String bephax$translate(String text) {
        return Lang.ui(text);
    }
}
