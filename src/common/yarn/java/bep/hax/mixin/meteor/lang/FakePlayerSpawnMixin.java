package bep.hax.mixin.meteor.lang;

import meteordevelopment.meteorclient.systems.modules.player.FakePlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(
    value = {FakePlayer.class},
    remap = false
)
public abstract class FakePlayerSpawnMixin {
    public FakePlayerSpawnMixin() {
    }

    @ModifyConstant(
        method = {"fillTable"},
        constant = {@Constant(
            stringValue = "Spawn"
        )}
    )
    private String bephax$label(String text) {
        return "Spawn Fake Player";
    }
}
