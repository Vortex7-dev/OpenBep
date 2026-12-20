package bep.hax.mixin;

import bep.hax.modules.GrimScaffold;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({Player.class})
public class GrimScaffoldMixin {
    public GrimScaffoldMixin() {
    }

    @ModifyExpressionValue(
        method = {"maybeBackOffFromEdge"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;isStayingOnGroundSurface()Z"
        )}
    )
    private boolean bephax$clipAtLedge(boolean original) {
        return original || this.bephax$safeWalking();
    }

    @Inject(
        method = {"maybeBackOffFromEdge"},
        at = {@At("RETURN")}
    )
    private void bephax$sneakOnClamp(Vec3 delta, MoverType movementType, CallbackInfoReturnable<Vec3> cir) {
        Vec3 moved = (Vec3)cir.getReturnValue();
        if ((moved.x != delta.x || moved.z != delta.z) && this.bephax$safeWalking()) {
            LocalPlayer player = Minecraft.getInstance().player;
            Input keys = player.input.keyPresses;
            if (!keys.shift()) {
                player.input.keyPresses = new Input(
                    keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), true, keys.sprint()
                );
            }
        }
    }

    @Unique
    private boolean bephax$safeWalking() {
        if ((Object)this != Minecraft.getInstance().player) {
            return false;
        } else {
            GrimScaffold scaffold = (GrimScaffold)Modules.get().get(GrimScaffold.class);
            return scaffold != null && scaffold.isSafeWalking();
        }
    }
}
