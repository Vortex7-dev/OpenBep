package bep.hax.mixin;

import bep.hax.managers.MiningManager;
import bep.hax.managers.SwapManager;
import bep.hax.util.RotationUtils;
import bep.hax.util.VanillaCrystalAttack;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({MultiPlayerGameMode.class})
public abstract class ClientPlayerInteractionManagerMixin {
    public ClientPlayerInteractionManagerMixin() {
    }

    @Inject(
        method = {"startDestroyBlock", "continueDestroyBlock"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$acquireMining(BlockPos pos, Direction face, CallbackInfoReturnable<Boolean> cir) {
        if (!MiningManager.get().controllerAction(pos)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(
        method = {"startDestroyBlock", "continueDestroyBlock"},
        at = {@At("RETURN")}
    )
    private void bephax$finishMining(BlockPos pos, Direction face, CallbackInfoReturnable<Boolean> cir) {
        MiningManager.get().controllerReturned();
    }

    @Inject(
        method = {"stopDestroyBlock"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$stopOwnedMining(CallbackInfo ci) {
        if (!MiningManager.get().controllerMayStop()) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"stopDestroyBlock"},
        at = {@At("RETURN")}
    )
    private void bephax$releaseMining(CallbackInfo ci) {
        MiningManager.get().controllerReturned();
    }

    @Inject(
        method = {"ensureHasSentCarriedItem"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$keepAttackHand(CallbackInfo ci) {
        if (VanillaCrystalAttack.isActive() || SwapManager.getInstance().isActingAsHeld()) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"useItem"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$resolveUseRotation(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (!RotationUtils.getInstance().prepareItemUse()) {
            cir.setReturnValue(InteractionResult.PASS);
        }
    }

    @Inject(
        method = {"useItem"},
        at = {@At("RETURN")}
    )
    private void bephax$releaseUnsentUseRotation(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        RotationUtils.getInstance().finishItemUse();
    }

    @ModifyExpressionValue(
        method = {"lambda$useItem$0"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getYRot()F"
        )}
    )
    private float bephax$useItemYaw(float original) {
        return RotationUtils.getInstance().getSentYaw();
    }

    @ModifyExpressionValue(
        method = {"lambda$useItem$0"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getXRot()F"
        )}
    )
    private float bephax$useItemPitch(float original) {
        return RotationUtils.getInstance().getSentPitch();
    }
}
