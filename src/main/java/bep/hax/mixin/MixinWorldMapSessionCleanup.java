package bep.hax.mixin;

import bep.hax.util.XaeroCleanupGuard;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.map.MapProcessor;
import xaero.map.WorldMapSession;

@Mixin(
    value = {WorldMapSession.class},
    remap = false
)
public abstract class MixinWorldMapSessionCleanup {
    public MixinWorldMapSessionCleanup() {
    }

    @Inject(
        method = {"cleanup"},
        at = {@At("HEAD")},
        remap = false
    )
    private void bep$beginCleanupGuard(CallbackInfo ci) {
        XaeroCleanupGuard.begin();
    }

    @Inject(
        method = {"cleanup"},
        at = {@At("RETURN")},
        remap = false
    )
    private void bep$endCleanupGuard(CallbackInfo ci) {
        XaeroCleanupGuard.end();
    }

    @WrapOperation(
        method = {"cleanup"},
        at = {@At(
            value = "INVOKE",
            target = "Lxaero/map/MapProcessor;isFinished()Z",
            remap = false
        )},
        remap = false
    )
    private boolean bep$boundedFinishWait(MapProcessor processor, Operation<Boolean> original) {
        return (Boolean)original.call(new Object[]{processor}) || XaeroCleanupGuard.expired();
    }
}
