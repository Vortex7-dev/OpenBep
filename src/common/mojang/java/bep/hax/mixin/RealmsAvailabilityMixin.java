package bep.hax.mixin;

import bep.hax.util.RealmsBlock;
import com.mojang.realmsclient.RealmsAvailability;
import com.mojang.realmsclient.RealmsAvailability.Result;
import java.util.concurrent.CompletableFuture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({RealmsAvailability.class})
public abstract class RealmsAvailabilityMixin {
    public RealmsAvailabilityMixin() {
    }

    @Inject(
        method = {"check"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private static void bephax$refuse(CallbackInfoReturnable<CompletableFuture<Result>> cir) {
        if (RealmsBlock.active()) {
            RealmsBlock.report("the availability check");
            cir.setReturnValue(CompletableFuture.completedFuture(new Result(RealmsBlock.refusal())));
        }
    }
}
