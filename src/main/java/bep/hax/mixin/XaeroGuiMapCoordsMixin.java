package bep.hax.mixin;

// Adapted from Musheor-Addon (https://github.com/musheck/Musheor-Addon) by musheck, GPL-3.0-or-later.

import bep.hax.modules.CoordHider;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;
import xaero.map.gui.GuiMap;

@Mixin(value = GuiMap.class, remap = false)
public abstract class XaeroGuiMapCoordsMixin {
    @ModifyExpressionValue(
        method = {"render", "method_25394"},
        at = @At(
            value = "INVOKE",
            target = "Lxaero/lib/client/config/ClientConfigManager;getEffective(Lxaero/lib/common/config/option/ConfigOption;)Ljava/lang/Object;",
            ordinal = 0,
            remap = false
        ),
        slice = @Slice(
            from = @At(
                value = "FIELD",
                target = "Lxaero/map/common/config/option/WorldMapProfiledConfigOptions;COORDINATES:Lxaero/lib/common/config/option/BooleanConfigOption;",
                remap = false
            )
        )
    )
    private Object bephax$hideCursorCoords(Object original) {
        CoordHider coordHider = Modules.get().get(CoordHider.class);
        return coordHider != null && coordHider.isActive() ? Boolean.FALSE : original;
    }
}
