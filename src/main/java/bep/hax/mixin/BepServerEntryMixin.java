package bep.hax.mixin;

import bep.hax.config.BepSettings;
import bep.hax.serverlist.ServerOrganizer;
import bep.hax.serverlist.gui.BepServerListWidgetAccessor;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList.OnlineServerEntry;
import net.minecraft.client.multiplayer.ServerData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({OnlineServerEntry.class})
public abstract class BepServerEntryMixin {
    @Shadow
    @Final
    private ServerData serverData;
    @Shadow
    @Final
    ServerSelectionList field_19117;

    public BepServerEntryMixin() {
    }

    @Inject(
        method = {"swap"},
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
        method = {"renderContent"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V"
        ),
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
                String alias = organizer.getDisplayName(this.serverData);
                if (alias == null || alias.isEmpty()) {
                    return originalText;
                } else if (originalText.equals(this.serverData.name)) {
                    return alias;
                } else {
                    return originalText.contains(this.serverData.name) ? originalText.replace(this.serverData.name, alias) : originalText;
                }
            }
        } else {
            return originalText;
        }
    }
}
