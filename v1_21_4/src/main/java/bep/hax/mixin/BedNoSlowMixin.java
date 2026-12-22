package bep.hax.mixin;

import bep.hax.util.NoSlowConfigHolder;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.Vec2f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// 1.21.4 has no ClientPlayerEntity.applyMovementSpeedFactors(Vec2f): the two move axes are
// scaled inline in tickMovement and only read in tickNewAi(), so the bed slow-down experiment
// spans that whole stretch instead of a single call.
@Mixin(
    value = {ClientPlayerEntity.class},
    priority = 1001
)
public abstract class BedNoSlowMixin {
    public BedNoSlowMixin() {
    }

    @Inject(
        method = {"tickMovement"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/tutorial/TutorialManager;onMovement(Lnet/minecraft/client/input/Input;)V",
            shift = At.Shift.BEFORE
        )}
    )
    private void bephax$bedItemInputBegin(CallbackInfo ci) {
        ClientPlayerEntity player = (ClientPlayerEntity)(Object)this;
        if (player == MinecraftClient.getInstance().player) {
            NoSlowConfigHolder.beginBedInput(player, player.input.getMovementInput());
        }
    }

    @Inject(
        method = {"tickNewAi"},
        at = {@At("HEAD")}
    )
    private void bephax$bedItemInputEnd(CallbackInfo ci) {
        ClientPlayerEntity player = (ClientPlayerEntity)(Object)this;
        if (player != MinecraftClient.getInstance().player) {
            return;
        }

        try {
            NoSlowConfigHolder.endBedInput(player.input.getMovementInput());
        } finally {
            NoSlowConfigHolder.closeBedInput();
        }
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
