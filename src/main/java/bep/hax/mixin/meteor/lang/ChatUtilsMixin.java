package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.IllegalFormatException;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    value = {ChatUtils.class},
    remap = false
)
public abstract class ChatUtilsMixin {
    @Unique
    private static final String bephax$TOGGLED = "Toggled (highlight)%s(default) %s(default).";

    public ChatUtilsMixin() {
    }

    @WrapOperation(
        method = {"sendMsg*"},
        at = {@At(
            value = "INVOKE",
            target = "Ljava/lang/String;format(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"
        )}
    )
    private static String bephax$translate(String template, Object[] args, Operation<String> original) {
        String translated = Lang.tr(template);
        if (translated != template) {
            try {
                return (String)original.call(
                    new Object[]{translated, "Toggled (highlight)%s(default) %s(default).".equals(template) ? bephax$toggledState(args) : args}
                );
            } catch (IllegalFormatException var5) {
            }
        }

        return (String)original.call(new Object[]{template, args});
    }

    @Unique
    private static Object[] bephax$toggledState(Object[] args) {
        return args.length == 2 && args[1] instanceof String state && state.length() >= 3 && state.charAt(0) == 167
            ? new Object[]{args[0], state.substring(0, 2) + Lang.tr(state.substring(2))}
            : args;
    }
}
