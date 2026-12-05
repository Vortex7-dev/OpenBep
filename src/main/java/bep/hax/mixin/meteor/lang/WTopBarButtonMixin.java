package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    targets = {"meteordevelopment/meteorclient/gui/widgets/WTopBar$WTopBarButton"},
    remap = false
)
public abstract class WTopBarButtonMixin {
    public WTopBarButtonMixin() {
    }

    @ModifyExpressionValue(
        method = {"onCalculateSize", "onRender"},
        at = {@At(
            value = "FIELD",
            target = "Lmeteordevelopment/meteorclient/gui/tabs/Tab;name:Ljava/lang/String;"
        )}
    )
    private String bephax$translate(String name) {
        return Lang.ui(name);
    }
}
