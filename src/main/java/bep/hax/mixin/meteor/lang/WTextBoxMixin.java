package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {WTextBox.class},
    remap = false
)
public abstract class WTextBoxMixin {
    @Shadow
    protected String placeholder;

    public WTextBoxMixin() {
    }

    @Inject(
        method = {"<init>(Ljava/lang/String;Ljava/lang/String;Lmeteordevelopment/meteorclient/gui/utils/CharFilter;Ljava/lang/Class;)V"},
        at = {@At("TAIL")}
    )
    private void bephax$translatePlaceholder(CallbackInfo ci) {
        this.placeholder = Lang.ui(this.placeholder);
    }
}
