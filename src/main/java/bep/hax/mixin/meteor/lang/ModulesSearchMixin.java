package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    value = {Modules.class},
    remap = false
)
public abstract class ModulesSearchMixin {
    public ModulesSearchMixin() {
    }

    @WrapOperation(
        method = {"searchSettingTitles"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/utils/Utils;searchLevenshteinDefault(Ljava/lang/String;Ljava/lang/String;Z)I"
        )}
    )
    private int bephax$searchTranslated(String title, String text, boolean caseSensitive, Operation<Integer> original) {
        int score = (Integer)original.call(new Object[]{title, text, caseSensitive});
        String translated = Lang.tr(title);
        return translated == title ? score : Math.min(score, (Integer)original.call(new Object[]{translated, text, caseSensitive}));
    }
}
