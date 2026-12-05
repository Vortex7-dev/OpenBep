package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import meteordevelopment.meteorclient.gui.widgets.WHorizontalSeparator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {WHorizontalSeparator.class},
    remap = false
)
public abstract class WHorizontalSeparatorMixin {
    @Shadow
    protected String text;

    public WHorizontalSeparatorMixin() {
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void bephax$translate(String text, CallbackInfo ci) {
        this.text = Lang.ui(this.text);
    }
}
