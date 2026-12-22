package bep.hax.mixin;

import bep.hax.modules.ElytraBounce;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.PingTracker;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ClientCommonPacketListenerImpl.class})
public abstract class ClientCommonNetworkHandlerMixin {
    public ClientCommonNetworkHandlerMixin() {
    }

    @Inject(
        method = {"handlePing"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$holdGlidePong(ClientboundPingPacket packet, CallbackInfo ci) {
        if (MeteorClient.mc.isSameThread()) {
            PingTracker.get().onPing();
            boolean hold = ChestSwapGlide.onPingMainThread(packet.getId());
            hold |= ElytraBounce.onPingMainThread(packet.getId());
            hold |= ChestSwapGlide.genericHoldPong(packet.getId());
            if (hold) {
                ci.cancel();
            } else {
                ChestSwapGlide.onPongSent(packet.getId());
            }
        }
    }
}
