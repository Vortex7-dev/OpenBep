package bep.hax.mixin;

import bep.hax.modules.UnfocusedFpsLimiter;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.InactivityFpsLimiter;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({InactivityFpsLimiter.class})
public abstract class FramerateLimitTrackerMixin {
    @Shadow
    @Final
    private GameOptions options;
    @Shadow
    private long lastInputTime;

    public FramerateLimitTrackerMixin() {
    }

    @Inject(
        method = {"update"},
        at = {@At("RETURN")},
        cancellable = true
    )
    private void bephax$capBackgroundFps(CallbackInfoReturnable<Integer> cir) {
        int cap = UnfocusedFpsLimiter.frameCap(this.lastInputTime);
        if (cap > 0) {
            cir.setReturnValue(Math.min(cap, (Integer)this.options.getMaxFps().getValue()));
        }
    }
}
