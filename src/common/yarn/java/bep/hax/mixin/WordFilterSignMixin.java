package bep.hax.mixin;

import bep.hax.util.WordFilterText;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.render.block.entity.AbstractSignBlockEntityRenderer;
import net.minecraft.block.entity.SignText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({AbstractSignBlockEntityRenderer.class})
public abstract class WordFilterSignMixin {
    public WordFilterSignMixin() {
    }

    @ModifyExpressionValue(
        method = {"updateRenderState"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/block/entity/SignBlockEntity;getFrontText()Lnet/minecraft/block/entity/SignText;"
        ), @At(
            value = "INVOKE",
            target = "Lnet/minecraft/block/entity/SignBlockEntity;getBackText()Lnet/minecraft/block/entity/SignText;"
        )}
    )
    private SignText bephax$filterSignText(SignText text) {
        return WordFilterText.sign(text);
    }
}
