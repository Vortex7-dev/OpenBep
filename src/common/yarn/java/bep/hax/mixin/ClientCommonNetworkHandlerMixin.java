package bep.hax.mixin;

import bep.hax.modules.ElytraBounce;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.PingTracker;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.network.packet.s2c.common.CommonPingS2CPacket;
import net.minecraft.client.network.ClientCommonNetworkHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ClientCommonNetworkHandler.class})
public abstract class ClientCommonNetworkHandlerMixin {
    public ClientCommonNetworkHandlerMixin() {
    }

    @Inject(
        method = {"onPing"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$holdGlidePong(CommonPingS2CPacket packet, CallbackInfo ci) {
        if (MeteorClient.mc.isOnThread()) {
            PingTracker.get().onPing();
            boolean hold = ChestSwapGlide.onPingMainThread(packet.getParameter());
            hold |= ElytraBounce.onPingMainThread(packet.getParameter());
            hold |= ChestSwapGlide.genericHoldPong(packet.getParameter());
            if (hold) {
                ci.cancel();
            } else {
                ChestSwapGlide.onPongSent(packet.getParameter());
            }
        }
    }
}
