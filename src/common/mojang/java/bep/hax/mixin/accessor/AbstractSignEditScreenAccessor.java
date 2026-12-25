package bep.hax.mixin.accessor;

import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({AbstractSignEditScreen.class})
public interface AbstractSignEditScreenAccessor {
    @Mutable
    @Accessor("messages")
    void setMessages(String[] messages);
}
