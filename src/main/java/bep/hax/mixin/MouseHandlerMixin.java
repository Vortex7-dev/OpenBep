package bep.hax.mixin;

import bep.hax.modules.WheelPicker;
import net.minecraft.client.input.MouseInput;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Mouse.class})
public class MouseHandlerMixin {
    public MouseHandlerMixin() {
    }

    @Inject(
        method = {"updateMouse"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$freezeCameraForWheel(CallbackInfo ci) {
        if (WheelPicker.isWheelOpen()) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"onMouseButton"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$swallowClicksForWheel(long window, MouseInput button, int action, CallbackInfo ci) {
        if (action == 1 && WheelPicker.isWheelOpen()) {
            WheelPicker.onWheelClick(button.button());
            ci.cancel();
        }
    }
}
