package bep.hax.mixin;

import bep.hax.util.BetterChatConfigHolder;
import bep.hax.util.ChatFontRenderer;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.client.font.DrawnTextConsumer.Transformation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    targets = {"net/minecraft/client/gui/hud/ChatHud$Interactable"}
)
public class ChatHudInteractableMixin {
    @Shadow
    @Final
    private DrawContext context;

    public ChatHudInteractableMixin() {
    }

    @ModifyExpressionValue(
        method = {"text"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/font/DrawnTextConsumer$Transformation;withOpacity(F)Lnet/minecraft/client/font/DrawnTextConsumer$Transformation;"
        )}
    )
    private Transformation bephax$customFontChat(Transformation transformation, int y, float opacity, OrderedText text) {
        return !ChatFontRenderer.tryCapture(this.context, y, opacity, text) ? transformation : transformation.withOpacity(0.0F);
    }

    @Inject(
        method = {"fill"},
        at = {@At("HEAD")},
        cancellable = true,
        require = 0
    )
    private void bephax$noChatBackground(int x1, int y1, int x2, int y2, int color, CallbackInfo ci) {
        if ((color & 16777215) == 0 && BetterChatConfigHolder.noChatBackground()) {
            ci.cancel();
        }
    }
}
