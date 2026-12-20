package bep.hax.mixin;

// Adapted from Musheor-Addon (https://github.com/musheck/Musheor-Addon) by musheck, GPL-3.0-or-later.

import bep.hax.modules.CoordHider;
import java.util.List;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xaero.hud.minimap.info.BuiltInInfoDisplays;
import xaero.hud.minimap.info.InfoDisplay;
import xaero.hud.minimap.info.render.compile.InfoDisplayCompiler;
import xaero.hud.minimap.module.MinimapSession;

@Mixin(value = InfoDisplayCompiler.class, remap = false)
public abstract class XaeroInfoDisplayCompilerMixin {
    @Shadow
    @Final
    private List<Text> compiledLines;

    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void bephax$hideCoords(
        InfoDisplay<?> infoDisplay, MinimapSession session, int size, BlockPos playerPos, CallbackInfoReturnable<List<Text>> cir
    ) {
        if (infoDisplay != BuiltInInfoDisplays.COORDINATES
            && infoDisplay != BuiltInInfoDisplays.OVERWORLD_COORDINATES
            && infoDisplay != BuiltInInfoDisplays.CHUNK_COORDINATES) {
            return;
        }

        CoordHider coordHider = Modules.get().get(CoordHider.class);
        if (coordHider == null || !coordHider.isActive()) {
            return;
        }

        this.compiledLines.clear();
        cir.setReturnValue(this.compiledLines);
    }
}
