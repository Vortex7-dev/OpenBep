package bep.hax.mixin;

// Adapted from Musheor-Addon (https://github.com/musheck/Musheor-Addon) by musheck, GPL-3.0-or-later.

import bep.hax.modules.CoordHider;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.gui.hud.debug.DebugHudLines;
import net.minecraft.client.gui.hud.debug.PlayerSectionPositionDebugHudEntry;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerSectionPositionDebugHudEntry.class)
public class PlayerSectionPositionDebugHudMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void bephax$hideSectionPosition(DebugHudLines lines, World world, WorldChunk clientChunk, WorldChunk chunk, CallbackInfo ci) {
        CoordHider coordHider = Modules.get().get(CoordHider.class);
        if (coordHider != null && coordHider.isActive()) {
            ci.cancel();
        }
    }
}
