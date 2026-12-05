package bep.hax.mixin;

import bep.hax.util.FadedGuiElement;
import bep.hax.util.ScreenFade;
import net.minecraft.client.gui.render.state.SimpleGuiElementRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    targets = {"net/minecraft/client/gui/render/state/GuiRenderState$Layer"}
)
public abstract class GuiLayerFadeMixin {
    @Unique
    private boolean bephax$faded;
    @Unique
    private float bephax$fadeAlpha;

    public GuiLayerFadeMixin() {
    }

    @Inject(
        method = {"addItem", "addText", "addSpecialElement"},
        at = {@At("HEAD")}
    )
    private void bephax$tagDeferred(CallbackInfo ci) {
        if (ScreenFade.capturing()) {
            this.bephax$faded = true;
            this.bephax$fadeAlpha = ScreenFade.alpha();
        }
    }

    @ModifyVariable(
        method = {"addSimpleElement"},
        at = @At("HEAD"),
        argsOnly = true
    )
    private SimpleGuiElementRenderState bephax$fadeSimple(SimpleGuiElementRenderState element) {
        if (ScreenFade.capturing()) {
            this.bephax$faded = true;
            this.bephax$fadeAlpha = ScreenFade.alpha();
            return new FadedGuiElement(element, this.bephax$fadeAlpha);
        } else {
            return (SimpleGuiElementRenderState)(this.bephax$faded ? new FadedGuiElement(element, this.bephax$fadeAlpha) : element);
        }
    }

    @ModifyVariable(
        method = {"addPreparedText"},
        at = @At("HEAD"),
        argsOnly = true
    )
    private SimpleGuiElementRenderState bephax$fadePreparedText(SimpleGuiElementRenderState element) {
        return (SimpleGuiElementRenderState)(this.bephax$faded ? new FadedGuiElement(element, this.bephax$fadeAlpha) : element);
    }
}
