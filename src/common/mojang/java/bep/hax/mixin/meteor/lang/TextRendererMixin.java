package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import meteordevelopment.meteorclient.renderer.text.VanillaTextRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    value = {TextRenderer.class},
    remap = false
)
public interface TextRendererMixin {
    @ModifyReturnValue(
        method = {"get"},
        at = {@At("RETURN")}
    )
    private static TextRenderer bephax$vanillaForCjk(TextRenderer renderer) {
        return (TextRenderer)(Lang.vanillaFont() ? VanillaTextRenderer.INSTANCE : renderer);
    }
}
