package bep.hax.mixin;

import bep.hax.util.NoSlowConfigHolder;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.input.Input;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.Vec2f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// 1.21.4 has no ClientPlayerEntity.applyMovementSpeedFactors(Vec2f): the movement input
// is produced by Input.getMovementInput(), so the bed slow-down hooks that call instead.
@Mixin(
    value = {ClientPlayerEntity.class},
    priority = 1001
)
public abstract class BedNoSlowMixin {
    public BedNoSlowMixin() {
    }

    @WrapOperation(
        method = {"tickMovement"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/input/Input;getMovementInput()Lnet/minecraft/util/math/Vec2f;"
        )},
        require = 1
    )
    private Vec2f bephax$bedItemInput(Input input, Operation<Vec2f> original) {
        ClientPlayerEntity player = (ClientPlayerEntity)(Object)this;
        NoSlowConfigHolder.beginBedInput(player, input.getMovementInput());
        Vec2f result;
        try {
            result = (Vec2f)original.call(new Object[]{input});
            NoSlowConfigHolder.endBedInput(result);
        } finally {
            NoSlowConfigHolder.closeBedInput();
        }
        return result;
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
