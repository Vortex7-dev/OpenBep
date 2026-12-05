package bep.hax.mixin;

import bep.hax.util.SprintAnimationReset;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({MultiPlayerGameMode.class})
public abstract class AttackAnimationGameModeMixin {
    public AttackAnimationGameModeMixin() {
    }

    @WrapOperation(
        method = {"attack"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientCommonPacketListenerImpl;send(Lnet/minecraft/network/protocol/Packet;)V"
        )},
        require = 1
    )
    private void bephax$markPredictedAttack(net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl connection, Packet<?> packet, Operation<Void> original) {
        SprintAnimationReset.withLocalAttack(packet, () -> original.call(new Object[]{connection, packet}));
    }
}
