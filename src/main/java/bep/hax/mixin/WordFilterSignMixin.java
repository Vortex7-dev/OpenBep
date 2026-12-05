package bep.hax.mixin;

import bep.hax.util.WordFilterText;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.blockentity.AbstractSignRenderer;
import net.minecraft.world.level.block.entity.SignText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({AbstractSignRenderer.class})
public abstract class WordFilterSignMixin {
    public WordFilterSignMixin() {
    }

    @ModifyExpressionValue(
        method = {"extractRenderState"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/entity/SignBlockEntity;getFrontText()Lnet/minecraft/world/level/block/entity/SignText;"
        ), @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/entity/SignBlockEntity;getBackText()Lnet/minecraft/world/level/block/entity/SignText;"
        )}
    )
    private SignText bephax$filterSignText(SignText text) {
        return WordFilterText.sign(text);
    }
}
