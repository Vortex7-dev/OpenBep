package bep.hax.mixin.accessor;

import net.minecraft.client.gui.screen.multiplayer.MultiplayerServerListWidget;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({MultiplayerScreen.class})
public interface MultiplayerScreenAccessor {
    @Accessor("serverListWidget")
    MultiplayerServerListWidget getServerListWidget();
}
