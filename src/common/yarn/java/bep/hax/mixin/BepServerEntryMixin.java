package bep.hax.mixin;

import bep.hax.config.BepSettings;
import bep.hax.serverlist.ServerOrganizer;
import bep.hax.serverlist.gui.BepServerListWidgetAccessor;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerServerListWidget;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerServerListWidget.ServerEntry;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ServerEntry.class})
public abstract class BepServerEntryMixin {
    @Shadow
    @Final
    private ServerInfo server;
    @Shadow
    @Final
    MultiplayerServerListWidget field_19117;

    public BepServerEntryMixin() {
    }

    @Inject(
        method = {"swapEntries"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bep$onSwap(int currentIndex, int newIndex, CallbackInfo ci) {
        if (this.field_19117 instanceof BepServerListWidgetAccessor accessor && !accessor.bep$getCurrentEntries().isEmpty()) {
            accessor.bep$swapEntries(currentIndex, newIndex);
            ci.cancel();
        }
    }

    @ModifyArg(
        method = {"render"},
        at = {
            @At(
                value = "INVOKE",
                target = "Lnet/minecraft/client/gui/DrawContext;drawTextWithShadow(Lnet/minecraft/client/font/TextRenderer;Ljava/lang/String;III)V"
            ),
            @At(
                value = "INVOKE",
                target = "Lnet/minecraft/client/gui/DrawContext;drawTextWithShadow(Lnet/minecraft/client/font/TextRenderer;Ljava/lang/String;III)I"
            )
        },
        index = 1,
        require = 0
    )
    private String bep$modifyServerNameString(String originalText) {
        return this.bep$replaceServerName(originalText);
    }

    @Unique
    private String bep$replaceServerName(String originalText) {
        if (originalText != null && BepSettings.serverFolders()) {
            ServerOrganizer organizer = ServerOrganizer.get();
            if (organizer == null) {
                return originalText;
            } else {
                String alias = organizer.getDisplayName(this.server);
                if (alias == null || alias.isEmpty()) {
                    return originalText;
                } else if (originalText.equals(this.server.name)) {
                    return alias;
                } else {
                    return originalText.contains(this.server.name) ? originalText.replace(this.server.name, alias) : originalText;
                }
            }
        } else {
            return originalText;
        }
    }
}
