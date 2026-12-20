package bep.hax.mixin;

// Adapted from Musheor-Addon (https://github.com/musheck/Musheor-Addon) by musheck, GPL-3.0-or-later.

import bep.hax.modules.CoordHider;
import java.util.List;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.gui.hud.DebugHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.21.8 builds the debug screen as plain lines, so CoordHider drops the position lines
 * (XYZ, Block, Chunk, target block/fluid) instead of cancelling per-entry renderers.
 */
@Mixin({DebugHud.class})
public class DebugHudMixin {
    @Inject(method = {"getLeftText"}, at = {@At("RETURN")})
    private void bephax$hidePositionLines(CallbackInfoReturnable<List<String>> cir) {
        CoordHider coordHider = Modules.get().get(CoordHider.class);
        if (coordHider == null || !coordHider.isActive()) {
            return;
        }

        List<String> lines = cir.getReturnValue();
        if (lines != null) {
            lines.removeIf(DebugHudMixin::isPositionLine);
        }
    }

    @Inject(method = {"getRightText"}, at = {@At("RETURN")})
    private void bephax$hideTargetLines(CallbackInfoReturnable<List<String>> cir) {
        CoordHider coordHider = Modules.get().get(CoordHider.class);
        if (coordHider == null || !coordHider.isActive()) {
            return;
        }

        List<String> lines = cir.getReturnValue();
        if (lines != null) {
            lines.removeIf(DebugHudMixin::isTargetLine);
        }
    }

    private static boolean isPositionLine(String line) {
        return line.startsWith("XYZ:") || line.startsWith("Block:") || line.startsWith("Chunk:") || line.startsWith("Chunk-relative:");
    }

    private static boolean isTargetLine(String line) {
        return line.startsWith("Targeted Block:") || line.startsWith("Targeted Fluid:");
    }
}
