package bep.hax.mixin;

import bep.hax.util.FadedGuiElement;
import bep.hax.util.ScreenFade;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    targets = {"net/minecraft/client/gui/render/state/GuiRenderState$Node"}
)
public abstract class GuiLayerFadeMixin {
    @Unique
    private boolean bephax$faded;
    @Unique
    private float bephax$fadeAlpha;

    public GuiLayerFadeMixin() {
    }

    @Inject(
        method = {"submitItem", "submitText", "submitPicturesInPictureState"},
        at = {@At("HEAD")}
    )
    private void bephax$tagDeferred(CallbackInfo ci) {
        if (ScreenFade.capturing()) {
            this.bephax$faded = true;
            this.bephax$fadeAlpha = ScreenFade.alpha();
        }
    }

    @ModifyVariable(
        method = {"submitGuiElement"},
        at = @At("HEAD"),
        argsOnly = true
    )
    private GuiElementRenderState bephax$fadeSimple(GuiElementRenderState element) {
        if (ScreenFade.capturing()) {
            this.bephax$faded = true;
            this.bephax$fadeAlpha = ScreenFade.alpha();
            return new FadedGuiElement(element, this.bephax$fadeAlpha);
        } else {
            return (GuiElementRenderState)(this.bephax$faded ? new FadedGuiElement(element, this.bephax$fadeAlpha) : element);
        }
    }

    @ModifyVariable(
        method = {"submitGlyph"},
        at = @At("HEAD"),
        argsOnly = true
    )
    private GuiElementRenderState bephax$fadePreparedText(GuiElementRenderState element) {
        return (GuiElementRenderState)(this.bephax$faded ? new FadedGuiElement(element, this.bephax$fadeAlpha) : element);
    }
}
