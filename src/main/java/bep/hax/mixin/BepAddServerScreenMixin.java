package bep.hax.mixin;

import bep.hax.config.BepSettings;
import bep.hax.serverlist.ServerMetadata;
import bep.hax.serverlist.ServerOrganizer;
import bep.hax.serverlist.gui.BepFolderNavigation;
import bep.hax.util.Lang;
import net.minecraft.text.Text;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.gui.screen.multiplayer.AddServerScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ServerInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({AddServerScreen.class})
public abstract class BepAddServerScreenMixin extends Screen {
    @Shadow
    @Final
    private ServerInfo server;
    @Shadow
    @Final
    private Screen parent;
    @Shadow
    private TextFieldWidget addressField;
    @Unique
    private TextFieldWidget bep$aliasField;
    @Unique
    private String bep$originalAddress;

    protected BepAddServerScreenMixin(Text title) {
        super(title);
    }

    @Inject(
        method = {"init"},
        at = {@At("TAIL")}
    )
    private void bep$onInit(CallbackInfo ci) {
        if (BepSettings.serverFolders()) {
            this.bep$originalAddress = this.server.address;
            int aliasY = 156;
            this.bep$aliasField = new TextFieldWidget(this.textRenderer, this.width / 2 - 100, aliasY, 200, 20, Text.literal(Lang.tr("Alias")));
            this.bep$aliasField.setMaxLength(128);
            this.bep$aliasField.setPlaceholder(Text.literal(Lang.tr("Display alias (optional)")).styled(s -> s.withColor(7368816)));
            if (this.bep$originalAddress != null && !this.bep$originalAddress.isEmpty()) {
                ServerOrganizer organizer = ServerOrganizer.get();
                if (organizer != null) {
                    ServerMetadata meta = organizer.getMetadata(this.bep$originalAddress);
                    if (meta != null && meta.hasDisplayName()) {
                        this.bep$aliasField.setText(meta.getDisplayName());
                    }
                }
            }

            this.addDrawableChild(this.bep$aliasField);
        }
    }

    @Inject(
        method = {"addAndClose"},
        at = {@At("HEAD")}
    )
    private void bep$onAddAndClose(CallbackInfo ci) {
        if (BepSettings.serverFolders() && this.bep$aliasField != null) {
            String alias = this.bep$aliasField.getText().trim();
            String serverAddress = this.addressField.getText().trim();
            if (!serverAddress.isEmpty()) {
                ServerOrganizer organizer = ServerOrganizer.get();
                if (organizer != null) {
                    boolean adding = this.bep$originalAddress == null || this.bep$originalAddress.isEmpty();
                    if (adding) {
                        if (this.parent instanceof BepFolderNavigation navigation && navigation.bep$getCurrentFolderId() != null) {
                            organizer.setServerFolder(serverAddress, navigation.bep$getCurrentFolderId());
                        }
                    } else if (!this.bep$originalAddress.equalsIgnoreCase(serverAddress)) {
                        ServerMetadata old = organizer.getMetadata(this.bep$originalAddress);
                        if (old != null) {
                            if (old.getFolderId() != null) {
                                organizer.setServerFolder(serverAddress, old.getFolderId());
                            }

                            organizer.removeServerMetadata(this.bep$originalAddress);
                        } else {
                            organizer.moveImplicitRootOrder(this.bep$originalAddress, serverAddress);
                        }
                    }

                    if (!alias.isEmpty()) {
                        organizer.setDisplayName(serverAddress, alias);
                    } else if (organizer.getMetadata(serverAddress) != null) {
                        organizer.setDisplayName(serverAddress, null);
                    }
                }
            }
        }
    }
}
