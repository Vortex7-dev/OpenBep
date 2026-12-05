package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.IllegalFormatException;
import meteordevelopment.meteorclient.utils.render.prompts.Prompt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    value = {Prompt.class},
    remap = false
)
public abstract class PromptMixin {
    public PromptMixin() {
    }

    @WrapOperation(
        method = {"message(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/Object;"},
        at = {@At(
            value = "INVOKE",
            target = "Ljava/lang/String;format(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"
        )}
    )
    private String bephax$translate(String template, Object[] args, Operation<String> original) {
        String translated = Lang.tr(template);
        if (translated != template) {
            try {
                return (String)original.call(new Object[]{translated, args});
            } catch (IllegalFormatException var6) {
            }
        }

        return (String)original.call(new Object[]{template, args});
    }
}
