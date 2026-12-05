package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import meteordevelopment.meteorclient.gui.themes.meteor.widgets.pressable.WMeteorConfirmedButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    value = {WMeteorConfirmedButton.class},
    remap = false
)
public abstract class WMeteorConfirmedButtonMixin {
    public WMeteorConfirmedButtonMixin() {
    }

    @ModifyExpressionValue(
        method = {"onRender"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/gui/themes/meteor/widgets/pressable/WMeteorConfirmedButton;getText()Ljava/lang/String;"
        )}
    )
    private String bephax$translate(String text) {
        return Lang.ui(text);
    }
}
