package bep.hax.mixin.meteor;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    targets = {"meteordevelopment/meteorclient/systems/modules/world/HighwayBuilder$State$1"},
    remap = false
)
public abstract class HighwayBuilderCenterMixin {
    public HighwayBuilderCenterMixin() {
    }

    @WrapWithCondition(
        method = {"stop"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;setVelocity(DDD)V",
            remap = true
        )},
        require = 1
    )
    private boolean bephax$keepMomentum(ClientPlayerEntity player, double x, double y, double z) {
        return false;
    }

    @WrapWithCondition(
        method = {"stop"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;setPosition(DDD)V",
            remap = true
        )},
        require = 1
    )
    private boolean bephax$keepPosition(ClientPlayerEntity player, double x, double y, double z) {
        return false;
    }
}
