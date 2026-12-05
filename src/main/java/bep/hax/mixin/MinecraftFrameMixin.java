package bep.hax.mixin;

import bep.hax.modules.UnfocusedFpsLimiter;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin({MinecraftClient.class})
public abstract class MinecraftFrameMixin {
    public MinecraftFrameMixin() {
    }

    @ModifyArg(
        method = {"render"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/GameRenderer;render(Lnet/minecraft/client/render/RenderTickCounter;Z)V"
        ),
        index = 1
    )
    private boolean bephax$skipWorldRender(boolean renderWorld) {
        return renderWorld && !UnfocusedFpsLimiter.skipWorldRender();
    }
}
