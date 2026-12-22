package bep.hax.mixin;

import bep.hax.util.WordFilterText;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.blockentity.AbstractSignRenderer;
import net.minecraft.client.renderer.blockentity.state.SignRenderState;
import net.minecraft.world.level.block.entity.SignText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({AbstractSignRenderer.class})
public abstract class WordFilterSignMixin {
    public WordFilterSignMixin() {
    }

    // submit reads SignRenderState.frontText/backText (extractRenderState only writes them,
    // and the SignBlockEntity getters no longer exist), so filter the field reads.
    @ModifyExpressionValue(
        method = {"submit"},
        at = {@At(
            value = "FIELD",
            opcode = 180,
            target = "Lnet/minecraft/client/renderer/blockentity/state/SignRenderState;frontText:Lnet/minecraft/world/level/block/entity/SignText;"
        ), @At(
            value = "FIELD",
            opcode = 180,
            target = "Lnet/minecraft/client/renderer/blockentity/state/SignRenderState;backText:Lnet/minecraft/world/level/block/entity/SignText;"
        )}
    )
    private SignText bephax$filterSignText(SignText text) {
        return WordFilterText.sign(text);
    }
}
