package bep.hax.mixin;

import bep.hax.util.WordFilter;
import bep.hax.util.WordFilterText;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.text.Text;
import net.minecraft.client.render.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({EntityRenderer.class})
public abstract class WordFilterNameTagMixin {
    public WordFilterNameTagMixin() {
    }

    @ModifyExpressionValue(
        method = {"updateRenderState"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/entity/EntityRenderer;getDisplayName(Lnet/minecraft/entity/Entity;)Lnet/minecraft/text/Text;"
        )}
    )
    private Text bephax$filterNameTag(Text name) {
        return WordFilterText.component(WordFilter.Surface.NAMETAGS, name);
    }
}
