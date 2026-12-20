package bep.hax.mixin;

import bep.hax.util.RealmsBlock;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.realms.RealmsAvailability;
import net.minecraft.client.realms.RealmsAvailability.Info;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({RealmsAvailability.class})
public abstract class RealmsAvailabilityMixin {
    public RealmsAvailabilityMixin() {
    }

    @Inject(
        method = {"checkInternal"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private static void bephax$refuse(CallbackInfoReturnable<CompletableFuture<Info>> cir) {
        if (RealmsBlock.active()) {
            RealmsBlock.report("the availability check");
            cir.setReturnValue(CompletableFuture.completedFuture(new Info(RealmsBlock.refusal())));
        }
    }
}
