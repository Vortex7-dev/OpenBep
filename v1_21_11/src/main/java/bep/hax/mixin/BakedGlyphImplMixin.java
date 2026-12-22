package bep.hax.mixin;

import bep.hax.emoji.ColoredGlyphAccess;
import bep.hax.emoji.EmojiGlyphAccess;
import net.minecraft.client.font.BakedGlyphImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin({BakedGlyphImpl.class})
public class BakedGlyphImplMixin implements ColoredGlyphAccess, EmojiGlyphAccess {
    @Unique
    private boolean bephax$emoji;

    public BakedGlyphImplMixin() {
    }

    @Override
    public void bephax$setEmoji(boolean emoji) {
        this.bephax$emoji = emoji;
    }

    @Override
    public boolean bephax$isEmoji() {
        return this.bephax$emoji;
    }
}
