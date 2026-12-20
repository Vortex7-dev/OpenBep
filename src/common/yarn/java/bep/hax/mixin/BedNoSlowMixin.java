package bep.hax.mixin;

import bep.hax.util.NoSlowConfigHolder;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.util.math.Vec2f;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {ClientPlayerEntity.class},
    priority = 1001
)
public abstract class BedNoSlowMixin {
    public BedNoSlowMixin() {
    }

    @WrapOperation(
        method = {"tickMovementInput"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;applyMovementSpeedFactors(Lnet/minecraft/util/math/Vec2f;)Lnet/minecraft/util/math/Vec2f;"
        )},
        require = 1
    )
    private Vec2f bephax$bedItemInput(ClientPlayerEntity player, Vec2f input, Operation<Vec2f> original) {
        NoSlowConfigHolder.beginBedInput(player, input);

        Vec2f var5;
        try {
            Vec2f result = (Vec2f)original.call(new Object[]{player, input});
            NoSlowConfigHolder.endBedInput(result);
            var5 = result;
        } finally {
            NoSlowConfigHolder.closeBedInput();
        }

        return var5;
    }

    @Inject(
        method = {"sendMovementPackets"},
        at = {@At("HEAD")}
    )
    private void bephax$bedBeforeSend(CallbackInfo ci) {
        NoSlowConfigHolder.beforeBedSend();
    }

    @Inject(
        method = {"sendMovementPackets"},
        at = {@At("TAIL")}
    )
    private void bephax$bedAfterSend(CallbackInfo ci) {
        NoSlowConfigHolder.afterBedSend();
    }
}
