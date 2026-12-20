package bep.hax.mixin;

import bep.hax.util.SprintAnimationReset;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.packet.Packet;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({ClientPlayerInteractionManager.class})
public abstract class AttackAnimationGameModeMixin {
    public AttackAnimationGameModeMixin() {
    }

    @WrapOperation(
        method = {"attackEntity"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayNetworkHandler;sendPacket(Lnet/minecraft/network/packet/Packet;)V"
        )},
        require = 1
    )
    private void bephax$markPredictedAttack(ClientPlayNetworkHandler connection, Packet<?> packet, Operation<Void> original) {
        SprintAnimationReset.withLocalAttack(packet, () -> original.call(new Object[]{connection, packet}));
    }
}
