package bep.hax.mixin;

import bep.hax.modules.ControlFly;
import bep.hax.modules.ElytraBounce;
import bep.hax.modules.Pitch40;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.RotationUtils;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ClientPacketListener.class})
public abstract class ClientPlayNetworkHandlerMixin {
    public ClientPlayNetworkHandlerMixin() {
    }

    @Inject(
        method = {"handleMovePlayer"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/Connection;send(Lnet/minecraft/network/protocol/Packet;)V",
            ordinal = 0
        )}
    )
    private void bephax$resetAppliedRotation(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        RotationUtils.getInstance().beforeTeleportApplied((ClientPacketListener)(Object)this);
    }

    @Inject(
        method = {"handleMovePlayer"},
        at = {@At("HEAD")}
    )
    private void bephax$flushPongsBeforeTeleport(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        if (MeteorClient.mc.isSameThread()) {
            ChestSwapGlide.beforeTeleportApplied(packet);
            ElytraBounce.beforeTeleportApplied(packet);
            ControlFly.beforeTeleportApplied();
            Pitch40.beforeTeleportApplied();
        }
    }
}
