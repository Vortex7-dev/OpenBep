package bep.hax.mixin;

import bep.hax.util.NoSlowConfigHolder;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {LocalPlayer.class},
    priority = 1001
)
public abstract class BedNoSlowMixin {
    public BedNoSlowMixin() {
    }

    @WrapOperation(
        method = {"applyInput"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;modifyInput(Lnet/minecraft/world/phys/Vec2;)Lnet/minecraft/world/phys/Vec2;"
        )},
        require = 1
    )
    private Vec2 bephax$bedItemInput(LocalPlayer player, Vec2 input, Operation<Vec2> original) {
        NoSlowConfigHolder.beginBedInput(player, input);

        Vec2 var5;
        try {
            Vec2 result = (Vec2)original.call(new Object[]{player, input});
            NoSlowConfigHolder.endBedInput(result);
            var5 = result;
        } finally {
            NoSlowConfigHolder.closeBedInput();
        }

        return var5;
    }

    @Inject(
        method = {"sendPosition"},
        at = {@At("HEAD")}
    )
    private void bephax$bedBeforeSend(CallbackInfo ci) {
        NoSlowConfigHolder.beforeBedSend();
    }

    @Inject(
        method = {"sendPosition"},
        at = {@At("TAIL")}
    )
    private void bephax$bedAfterSend(CallbackInfo ci) {
        NoSlowConfigHolder.afterBedSend();
    }
}
