package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    targets = {"meteordevelopment/meteorclient/gui/themes/meteor/widgets/input/WMeteorDropdown$WValue"},
    remap = false
)
public abstract class WMeteorDropdownValueMixin {
    public WMeteorDropdownValueMixin() {
    }

    @WrapOperation(
        method = {"onCalculateSize", "onRender"},
        at = {@At(
            value = "INVOKE",
            target = "Ljava/lang/Object;toString()Ljava/lang/String;"
        )}
    )
    private String bephax$translate(Object value, Operation<String> original) {
        return Lang.value(value, (String)original.call(new Object[]{value}));
    }
}
