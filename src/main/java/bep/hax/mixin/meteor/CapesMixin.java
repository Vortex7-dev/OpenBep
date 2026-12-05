package bep.hax.mixin.meteor;

import bep.hax.config.BepConfig;
import meteordevelopment.meteorclient.utils.network.Capes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {Capes.class},
    remap = false
)
public class CapesMixin {
    public CapesMixin() {
    }

    @Inject(
        method = {"get"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private static void onGetCape(Player player, CallbackInfoReturnable<Identifier> cir) {
        if ((Boolean)BepConfig.disableMeteorCapes.get()) {
            cir.setReturnValue(null);
        }
    }
}
