package bep.hax.mixin;

import bep.hax.util.XaeroCleanupGuard;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import xaero.map.MapProcessor;

@Mixin(
    value = {MapProcessor.class},
    remap = false
)
public abstract class MixinMapProcessorLoadingWait {
    public MixinMapProcessorLoadingWait() {
    }

    @ModifyExpressionValue(
        method = {"waitForLoadingToFinish"},
        at = {@At(
            value = "FIELD",
            target = "Lxaero/map/MapProcessor;isLoading:Z",
            opcode = 180,
            remap = false
        )},
        remap = false
    )
    private boolean bep$boundedLoadingWait(boolean loading) {
        return loading && !XaeroCleanupGuard.expired();
    }
}
