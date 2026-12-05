package bep.hax.mixin;

import bep.hax.mixin.accessor.RealmsRequestAccessor;
import bep.hax.util.RealmsBlock;
import java.util.Set;
import net.minecraft.client.realms.RealmsClient;
import net.minecraft.client.realms.Request;
import net.minecraft.client.realms.exception.RealmsServiceException;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({RealmsClient.class})
public abstract class RealmsClientMixin {
    public RealmsClientMixin() {
    }

    @Inject(
        method = {"execute"},
        at = {@At("HEAD")}
    )
    private void bephax$refuse(Request<?> request, CallbackInfoReturnable<String> cir) throws RealmsServiceException {
        if (RealmsBlock.active()) {
            RealmsBlock.report(((RealmsRequestAccessor)request).getUrl());
            throw RealmsBlock.refusal();
        }
    }

    @Inject(
        method = {"fetchFeatureFlags"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$noFeatureFlags(CallbackInfoReturnable<Set<String>> cir) {
        if (RealmsBlock.active()) {
            RealmsBlock.report("the feature-flag request");
            cir.setReturnValue(Set.of());
        }
    }
}
