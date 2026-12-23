package bep.hax.mixin;

import bep.hax.managers.SwapManager;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({MultiPlayerGameMode.class})
public abstract class GameModeDropMixin {
    @Inject(
        method = {"dropItem(Lnet/minecraft/client/player/LocalPlayer;Z)V"},
        at = {@At("HEAD")}
    )
    private void bephax$onDrop(LocalPlayer player, boolean fullStack, CallbackInfo ci) {
        SwapManager.getInstance().onUserAction();
    }
}
