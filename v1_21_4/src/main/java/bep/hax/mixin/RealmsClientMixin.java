package bep.hax.mixin;

import bep.hax.mixin.accessor.RealmsRequestAccessor;
import bep.hax.util.RealmsBlock;
import net.minecraft.client.realms.RealmsClient;
import net.minecraft.client.realms.Request;
import net.minecraft.client.realms.exception.RealmsServiceException;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// 1.21.4 has no RealmsClient.fetchFeatureFlags(): every endpoint funnels through the private
// execute(Request), which this hook already refuses at HEAD while the block is active, so the
// feature-flag request cannot be issued either.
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
}
