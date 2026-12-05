package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import meteordevelopment.meteorclient.commands.Command;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    value = {Command.class},
    remap = false
)
public abstract class CommandMixin {
    public CommandMixin() {
    }

    @ModifyReturnValue(
        method = {"getDescription"},
        at = {@At("RETURN")}
    )
    private String bephax$translate(String description) {
        return Lang.tr(description);
    }
}
