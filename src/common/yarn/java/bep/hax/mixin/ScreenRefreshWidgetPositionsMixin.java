package bep.hax.mixin;

import bep.hax.serverlist.gui.BepFolderNavigation;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// MultiplayerScreen only declares refreshWidgetPositions() from 1.21.11 on; before that the
// window resize goes straight to the Screen implementation, so the hook lives on Screen and
// repositions the folder buttons of whichever folder-aware screen gets resized.
@Mixin({Screen.class})
public abstract class ScreenRefreshWidgetPositionsMixin {
    public ScreenRefreshWidgetPositionsMixin() {
    }

    @Inject(
        method = {"refreshWidgetPositions"},
        at = {@At("TAIL")}
    )
    private void bep$repositionFolderButtons(CallbackInfo ci) {
        if (this instanceof BepFolderNavigation navigation) {
            navigation.bep$updateWidgetPositions();
        }
    }
}
