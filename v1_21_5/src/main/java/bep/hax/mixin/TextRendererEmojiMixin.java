package bep.hax.mixin;

import bep.hax.emoji.EmojiData;
import net.minecraft.text.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    targets = {"net/minecraft/client/font/TextRenderer$Drawer"}
)
public class TextRendererEmojiMixin {
    @Unique
    private boolean bephax$emoji;

    public TextRendererEmojiMixin() {
    }

    @Inject(
        method = {"accept(ILnet/minecraft/text/Style;I)Z"},
        at = {@At("HEAD")}
    )
    private void bephax$tagEmoji(int index, Style style, int codePoint, CallbackInfoReturnable<Boolean> cir) {
        this.bephax$emoji = EmojiData.isEmoji(codePoint);
    }

    @ModifyVariable(
        method = {"accept(ILnet/minecraft/text/Style;I)Z"},
        at = {@At("STORE")},
        index = 9
    )
    private int bephax$forceEmojiColor(int color) {
        return this.bephax$emoji ? color & 0xFF000000 | 16777215 : color;
    }
}
