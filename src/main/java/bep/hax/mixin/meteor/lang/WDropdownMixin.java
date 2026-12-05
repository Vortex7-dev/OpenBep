package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import meteordevelopment.meteorclient.gui.widgets.input.WDropdown;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    value = {WDropdown.class},
    remap = false
)
public abstract class WDropdownMixin {
    public WDropdownMixin() {
    }

    @WrapOperation(
        method = {"onCalculateSize"},
        at = {@At(
            value = "INVOKE",
            target = "Ljava/lang/Object;toString()Ljava/lang/String;"
        )}
    )
    private String bephax$translate(Object value, Operation<String> original) {
        return Lang.value(value, (String)original.call(new Object[]{value}));
    }
}
