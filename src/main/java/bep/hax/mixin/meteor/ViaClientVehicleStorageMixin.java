package bep.hax.mixin.meteor;

import bep.hax.modules.MountFly;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(
    targets = {"com/viaversion/viaversion/protocols/v1_21to1_21_2/storage/ClientVehicleStorage"},
    remap = false
)
public class ViaClientVehicleStorageMixin {
    public ViaClientVehicleStorageMixin() {
    }

    @Inject(
        method = {"forwardMovement", "sidewaysMovement"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$nanSteer(CallbackInfoReturnable<Float> cir) {
        if (MountFly.nanActive()) {
            cir.setReturnValue(Float.NaN);
        }
    }
}
