package bep.hax.mixin.accessor;

import bep.hax.accessor.ChatScreenAccessor;
import net.minecraft.client.gui.screen.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin({ChatScreen.class})
public abstract class ChatScreenAccessorMixin implements ChatScreenAccessor {
    @Shadow
    private String originalChatText;

    @Override
    public String bephax$getInitial() {
        return this.originalChatText;
    }

    // 1.21.4-1.21.8 keep no restored-draft flag on the chat screen: a screen only ever opens with
    // the text it was constructed with, so there is never a draft to detect.
    @Override
    public boolean bephax$isDraft() {
        return false;
    }
}
