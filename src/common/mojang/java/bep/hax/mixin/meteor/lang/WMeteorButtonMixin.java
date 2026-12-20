package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import meteordevelopment.meteorclient.gui.themes.meteor.widgets.pressable.WMeteorButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    value = {WMeteorButton.class},
    remap = false
)
public abstract class WMeteorButtonMixin {
    public WMeteorButtonMixin() {
    }

    @ModifyExpressionValue(
        method = {"onRender"},
        at = {@At(
            value = "FIELD",
            target = "Lmeteordevelopment/meteorclient/gui/themes/meteor/widgets/pressable/WMeteorButton;text:Ljava/lang/String;"
        )}
    )
    private String bephax$translate(String text) {
        return Lang.ui(text);
    }
}
