package bep.hax.mixin;

import bep.hax.util.BetterTabConfigHolder;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {InGameHud.class},
    priority = 1100
)
public class InGameHudTabFadeMixin {
    public InGameHudTabFadeMixin() {
    }

    @Inject(
        method = {"renderPlayerList"},
        at = {@At("HEAD")}
    )
    private void bephax$advanceTabFade(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
        boolean targetVisible = MinecraftClient.getInstance().options.playerListKey.isPressed();
        BetterTabConfigHolder.updateFade(targetVisible);
    }

    @ModifyExpressionValue(
        method = {"renderPlayerList"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/option/KeyBinding;isPressed()Z"
        )}
    )
    private boolean bephax$keepRenderingWhileFading(boolean pressed) {
        return pressed || BetterTabConfigHolder.shouldRenderFade();
    }
}
