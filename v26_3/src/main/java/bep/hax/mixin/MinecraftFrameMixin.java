package bep.hax.mixin;

import bep.hax.modules.UnfocusedFpsLimiter;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin({Minecraft.class})
public abstract class MinecraftFrameMixin {
    public MinecraftFrameMixin() {
    }

    @ModifyArg(
        method = {"renderFrame"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;extract(Lnet/minecraft/client/DeltaTracker;Z)V"
        ),
        index = 1
    )
    private boolean bephax$skipWorldRender(boolean renderWorld) {
        return renderWorld && !UnfocusedFpsLimiter.skipWorldRender();
    }
}
