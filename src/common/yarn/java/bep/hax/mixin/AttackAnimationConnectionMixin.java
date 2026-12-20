package bep.hax.mixin;

import bep.hax.util.SprintAnimationReset;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.packet.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {ClientConnection.class},
    priority = 1001
)
public abstract class AttackAnimationConnectionMixin {
    public AttackAnimationConnectionMixin() {
    }

    @Inject(
        method = {"send(Lnet/minecraft/network/packet/Packet;Lio/netty/channel/ChannelFutureListener;)V"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/ClientConnection;send(Lnet/minecraft/network/packet/Packet;Lio/netty/channel/ChannelFutureListener;Z)V"
        )},
        cancellable = true,
        require = 1
    )
    private void bephax$prepareAcceptedSend(Packet<?> packet, ChannelFutureListener listener, CallbackInfo ci) {
        if (!SprintAnimationReset.beforeSend((ClientConnection)(Object)this, packet)) {
            ci.cancel();
        }
    }

    @WrapOperation(
        method = {"send(Lnet/minecraft/network/packet/Packet;Lio/netty/channel/ChannelFutureListener;)V"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/ClientConnection;send(Lnet/minecraft/network/packet/Packet;Lio/netty/channel/ChannelFutureListener;Z)V"
        )},
        require = 1
    )
    private void bephax$beforeAcceptedSend(ClientConnection connection, Packet<?> packet, ChannelFutureListener listener, boolean flush, Operation<Void> original) {
        try {
            original.call(new Object[]{connection, packet, listener, flush});
            SprintAnimationReset.forwarded(connection, packet);
        } catch (Error | RuntimeException var7) {
            SprintAnimationReset.invalidate();
            throw var7;
        }
    }
}
