package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox.ICompletionItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {WLabel.class},
    remap = false
)
public abstract class WLabelMixin {
    @Shadow
    protected String text;

    public WLabelMixin() {
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void bephax$translate(String text, boolean title, CallbackInfo ci) {
        if (!(this instanceof ICompletionItem)) {
            this.text = Lang.ui(this.text);
        }
    }

    @ModifyVariable(
        method = {"set"},
        at = @At("HEAD"),
        argsOnly = true
    )
    private String bephax$translateSet(String text) {
        return this instanceof ICompletionItem ? text : Lang.ui(text);
    }
}
