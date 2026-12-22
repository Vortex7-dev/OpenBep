package bep.hax.mixin;

import bep.hax.emoji.EmojiGlyphAccess;
import net.minecraft.client.font.BakedGlyph;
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
public class TextRendererDrawerEmojiMixin {
    @Unique
    private boolean bephax$emoji;

    public TextRendererDrawerEmojiMixin() {
    }

    @Inject(
        method = {"accept(ILnet/minecraft/text/Style;Lnet/minecraft/client/font/BakedGlyph;)Z"},
        at = {@At("HEAD")}
    )
    private void bephax$readEmoji(int index, Style style, BakedGlyph glyph, CallbackInfoReturnable<Boolean> cir) {
        this.bephax$emoji = glyph instanceof EmojiGlyphAccess access && access.bephax$isEmoji();
    }

    @ModifyVariable(
        method = {"accept(ILnet/minecraft/text/Style;Lnet/minecraft/client/font/BakedGlyph;)Z"},
        at = {@At("STORE")},
        index = 7
    )
    private int bephax$forceEmojiColor(int color) {
        return this.bephax$emoji ? color & 0xFF000000 | 16777215 : color;
    }
}
