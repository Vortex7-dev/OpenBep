package bep.hax.mixin.accessor;

import bep.hax.accessor.ChatScreenAccessor;
import net.minecraft.client.gui.screen.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin({ChatScreen.class})
public abstract class ChatScreenAccessorMixin implements ChatScreenAccessor {
    @Shadow
    private String originalChatText;
    @Shadow
    private boolean draft;

    @Override
    public String bephax$getInitial() {
        return this.originalChatText;
    }

    @Override
    public boolean bephax$isDraft() {
        return this.draft;
    }
}
