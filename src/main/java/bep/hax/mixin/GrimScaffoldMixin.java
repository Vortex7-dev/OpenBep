package bep.hax.mixin;

import bep.hax.modules.GrimScaffold;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.util.PlayerInput;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({PlayerEntity.class})
public class GrimScaffoldMixin {
    public GrimScaffoldMixin() {
    }

    @ModifyExpressionValue(
        method = {"adjustMovementForSneaking"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/entity/player/PlayerEntity;clipAtLedge()Z"
        )}
    )
    private boolean bephax$clipAtLedge(boolean original) {
        return original || this.bephax$safeWalking();
    }

    @Inject(
        method = {"adjustMovementForSneaking"},
        at = {@At("RETURN")}
    )
    private void bephax$sneakOnClamp(Vec3d delta, MovementType movementType, CallbackInfoReturnable<Vec3d> cir) {
        Vec3d moved = (Vec3d)cir.getReturnValue();
        if ((moved.x != delta.x || moved.z != delta.z) && this.bephax$safeWalking()) {
            ClientPlayerEntity player = MinecraftClient.getInstance().player;
            PlayerInput keys = player.input.playerInput;
            if (!keys.sneak()) {
                player.input.playerInput = new PlayerInput(
                    keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), true, keys.sprint()
                );
            }
        }
    }

    @Unique
    private boolean bephax$safeWalking() {
        if ((Object)this != MinecraftClient.getInstance().player) {
            return false;
        } else {
            GrimScaffold scaffold = (GrimScaffold)Modules.get().get(GrimScaffold.class);
            return scaffold != null && scaffold.isSafeWalking();
        }
    }
}
