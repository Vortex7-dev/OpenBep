package bep.hax.mixin;

import bep.hax.modules.UnfocusedFpsLimiter;
import com.mojang.blaze3d.platform.FramerateLimitTracker;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({FramerateLimitTracker.class})
public abstract class FramerateLimitTrackerMixin {
    @Shadow
    @Final
    private Options options;
    @Shadow
    private long latestInputTime;

    public FramerateLimitTrackerMixin() {
    }

    @Inject(
        method = {"getFramerateLimit"},
        at = {@At("RETURN")},
        cancellable = true
    )
    private void bephax$capBackgroundFps(CallbackInfoReturnable<Integer> cir) {
        int cap = UnfocusedFpsLimiter.frameCap(this.latestInputTime);
        if (cap > 0) {
            cir.setReturnValue(Math.min(cap, (Integer)this.options.framerateLimit().get()));
        }
    }
}
