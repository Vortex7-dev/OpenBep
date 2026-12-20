package bep.hax.mixin;

import bep.hax.util.RealmsBlock;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.gui.screen.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({TitleScreen.class})
public abstract class TitleScreenRealmsMixin {
    public TitleScreenRealmsMixin() {
    }

    @ModifyReturnValue(
        method = {"isRealmsNotificationsGuiDisplayed"},
        at = {@At("RETURN")}
    )
    private boolean bephax$noRealmsPolling(boolean enabled) {
        return enabled && !RealmsBlock.active();
    }
}
