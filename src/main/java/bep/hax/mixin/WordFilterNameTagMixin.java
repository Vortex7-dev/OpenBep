package bep.hax.mixin;

import bep.hax.util.WordFilter;
import bep.hax.util.WordFilterText;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({EntityRenderer.class})
public abstract class WordFilterNameTagMixin {
    public WordFilterNameTagMixin() {
    }

    @ModifyExpressionValue(
        method = {"extractNameTags(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;FDD)V"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;getNameTag(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/network/chat/Component;"
        )}
    )
    private Component bephax$filterNameTag(Component name) {
        return WordFilterText.component(WordFilter.Surface.NAMETAGS, name);
    }
}
