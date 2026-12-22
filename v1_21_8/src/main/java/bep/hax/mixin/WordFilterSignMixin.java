package bep.hax.mixin;

import bep.hax.util.WordFilterText;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.block.entity.SignText;
import net.minecraft.client.render.block.entity.AbstractSignBlockEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// 1.21.4-1.21.8 render a sign straight from its block entity, with no updateRenderState/SignRenderState
// in between (that arrives on 1.21.11), so the filter hooks the two SignText reads of the private
// render(...) overload instead.
@Mixin({AbstractSignBlockEntityRenderer.class})
public abstract class WordFilterSignMixin {
    public WordFilterSignMixin() {
    }

    @ModifyExpressionValue(
        method = {"render(Lnet/minecraft/block/entity/SignBlockEntity;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;IILnet/minecraft/block/BlockState;Lnet/minecraft/block/AbstractSignBlock;Lnet/minecraft/block/WoodType;Lnet/minecraft/client/model/Model;)V"},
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
