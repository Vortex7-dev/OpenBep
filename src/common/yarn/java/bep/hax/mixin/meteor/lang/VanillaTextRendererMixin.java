package bep.hax.mixin.meteor.lang;

import meteordevelopment.meteorclient.renderer.text.VanillaTextRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Meteor scales a batch of vanilla text only in end(), but the game's vertex buffer draws early
 * when the glyphs move to another font atlas page, which happens with CJK text. Those glyphs
 * come out unscaled and out of place. Scaling each string as it is written avoids that.
 */
@Mixin(value = VanillaTextRenderer.class, remap = false)
public abstract class VanillaTextRendererMixin {
    @Shadow
    public boolean scaleIndividually;

    @Inject(method = "begin", at = @At("HEAD"))
    private void bephax$scaleEachString(CallbackInfo ci) {
        this.scaleIndividually = true;
    }
}
