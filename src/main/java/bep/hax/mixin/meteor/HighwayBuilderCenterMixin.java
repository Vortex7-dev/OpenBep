package bep.hax.mixin.meteor;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.player.LocalPlayer;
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
            target = "Lnet/minecraft/client/player/LocalPlayer;setDeltaMovement(DDD)V",
            remap = true
        )},
        require = 1
    )
    private boolean bephax$keepMomentum(LocalPlayer player, double x, double y, double z) {
        return false;
    }

    @WrapWithCondition(
        method = {"stop"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;setPos(DDD)V",
            remap = true
        )},
        require = 1
    )
    private boolean bephax$keepPosition(LocalPlayer player, double x, double y, double z) {
        return false;
    }
}
