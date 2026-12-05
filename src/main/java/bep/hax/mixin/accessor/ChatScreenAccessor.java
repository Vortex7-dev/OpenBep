package bep.hax.mixin.accessor;

import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({ChatScreen.class})
public interface ChatScreenAccessor {
    @Accessor("initial")
    String bephax$getInitial();

    @Accessor("isDraft")
    boolean bephax$isDraft();
}
