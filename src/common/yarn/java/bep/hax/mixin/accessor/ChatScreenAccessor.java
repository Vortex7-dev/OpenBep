package bep.hax.mixin.accessor;

import net.minecraft.client.gui.screen.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({ChatScreen.class})
public interface ChatScreenAccessor {
    @Accessor("originalChatText")
    String bephax$getInitial();

    @Accessor("draft")
    boolean bephax$isDraft();
}
