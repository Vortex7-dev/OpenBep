package bep.hax.mixin;

import bep.hax.managers.MiningManager;
import bep.hax.managers.SwapManager;
import bep.hax.util.RotationUtils;
import bep.hax.util.VanillaCrystalAttack;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.util.Hand;
import net.minecraft.util.ActionResult;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({ClientPlayerInteractionManager.class})
public abstract class ClientPlayerInteractionManagerMixin {
    public ClientPlayerInteractionManagerMixin() {
    }

    @Inject(
        method = {"attackBlock", "updateBlockBreakingProgress"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$acquireMining(BlockPos pos, Direction face, CallbackInfoReturnable<Boolean> cir) {
        if (!MiningManager.get().controllerAction(pos)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(
        method = {"attackBlock", "updateBlockBreakingProgress"},
        at = {@At("RETURN")}
    )
    private void bephax$finishMining(BlockPos pos, Direction face, CallbackInfoReturnable<Boolean> cir) {
        MiningManager.get().controllerReturned();
    }

    @Inject(
        method = {"cancelBlockBreaking"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$stopOwnedMining(CallbackInfo ci) {
        if (!MiningManager.get().controllerMayStop()) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"cancelBlockBreaking"},
        at = {@At("RETURN")}
    )
    private void bephax$releaseMining(CallbackInfo ci) {
        MiningManager.get().controllerReturned();
    }

    @Inject(
        method = {"syncSelectedSlot"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$keepAttackHand(CallbackInfo ci) {
        if (VanillaCrystalAttack.isActive() || SwapManager.getInstance().isActingAsHeld()) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"interactItem"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$resolveUseRotation(PlayerEntity player, Hand hand, CallbackInfoReturnable<ActionResult> cir) {
        if (!RotationUtils.getInstance().prepareItemUse()) {
            cir.setReturnValue(ActionResult.PASS);
        }
    }

    @Inject(
        method = {"interactItem"},
        at = {@At("RETURN")}
    )
    private void bephax$releaseUnsentUseRotation(PlayerEntity player, Hand hand, CallbackInfoReturnable<ActionResult> cir) {
        RotationUtils.getInstance().finishItemUse();
    }

    @ModifyExpressionValue(
        method = {"method_41929"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/entity/player/PlayerEntity;getYaw()F"
        )}
    )
    private float bephax$useItemYaw(float original) {
        RotationUtils rotations = RotationUtils.getInstance();
        return rotations.isRotating() || rotations.isWireFresh() ? rotations.getSentYaw() : original;
    }

    @ModifyExpressionValue(
        method = {"method_41929"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/entity/player/PlayerEntity;getPitch()F"
        )}
    )
    private float bephax$useItemPitch(float original) {
        RotationUtils rotations = RotationUtils.getInstance();
        return rotations.isRotating() ? rotations.getSentPitch() : original;
    }
}
