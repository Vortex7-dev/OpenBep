package bep.hax.mixin;

import bep.hax.modules.ControlFly;
import bep.hax.modules.ElytraBounce;
import bep.hax.modules.FarmLag;
import bep.hax.modules.Pitch40;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.RotationUtils;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.network.packet.s2c.play.PlaySoundFromEntityS2CPacket;
import net.minecraft.network.packet.s2c.play.PlaySoundS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.sound.SoundCategory;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ClientPlayNetworkHandler.class})
public abstract class ClientPlayNetworkHandlerMixin {
    public ClientPlayNetworkHandlerMixin() {
    }

    @Inject(
        method = {"onPlayerPositionLook"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/ClientConnection;send(Lnet/minecraft/network/packet/Packet;)V",
            ordinal = 0
        )}
    )
    private void bephax$resetAppliedRotation(PlayerPositionLookS2CPacket packet, CallbackInfo ci) {
        RotationUtils.getInstance().beforeTeleportApplied((ClientPlayNetworkHandler)(Object)this);
    }

    @Inject(
        method = {"onPlaySound"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$muteFarmSounds(PlaySoundS2CPacket packet, CallbackInfo ci) {
        if (packet.getCategory() == SoundCategory.BLOCKS && FarmLag.skipBlockSounds()
            || packet.getCategory() == SoundCategory.PLAYERS && FarmLag.skipPlayerSounds()) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"onPlaySoundFromEntity"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$muteFarmEntitySounds(PlaySoundFromEntityS2CPacket packet, CallbackInfo ci) {
        if (packet.getCategory() == SoundCategory.BLOCKS && FarmLag.skipBlockSounds()
            || packet.getCategory() == SoundCategory.PLAYERS && FarmLag.skipPlayerSounds()) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"onPlayerPositionLook"},
        at = {@At("HEAD")}
    )
    private void bephax$flushPongsBeforeTeleport(PlayerPositionLookS2CPacket packet, CallbackInfo ci) {
        if (MeteorClient.mc.isOnThread()) {
            ChestSwapGlide.beforeTeleportApplied(packet);
            ElytraBounce.beforeTeleportApplied(packet);
            ControlFly.beforeTeleportApplied();
            Pitch40.beforeTeleportApplied();
        }
    }
}
