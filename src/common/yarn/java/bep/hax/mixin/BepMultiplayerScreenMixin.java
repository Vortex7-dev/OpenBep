package bep.hax.mixin;

import bep.hax.config.BepSettings;
import bep.hax.serverlist.ServerFolder;
import bep.hax.serverlist.ServerOrganizer;
import bep.hax.serverlist.gui.BepFolderEntry;
import bep.hax.serverlist.gui.BepFolderNavigation;
import bep.hax.serverlist.gui.BepServerListWidgetAccessor;
import bep.hax.serverlist.gui.EditFolderScreen;
import bep.hax.serverlist.gui.ServerOrganizerScreen;
import bep.hax.util.Lang;
import java.util.List;
import meteordevelopment.meteorclient.gui.GuiThemes;
import net.minecraft.text.Text;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerServerListWidget;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerServerListWidget.ServerEntry;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerServerListWidget.Entry;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({MultiplayerScreen.class})
public abstract class BepMultiplayerScreenMixin extends Screen implements BepFolderNavigation {
    @Shadow
    protected MultiplayerServerListWidget serverListWidget;
    @Unique
    private ButtonWidget bep$newFolderButton;
    @Unique
    private ButtonWidget bep$moveIntoFolderButton;
    @Unique
    private ButtonWidget bep$organizeButton;
    @Unique
    @Nullable
    private String bep$currentFolderId;

    protected BepMultiplayerScreenMixin(Text title) {
        super(title);
    }

    @Nullable
    @Override
    public String bep$getCurrentFolderId() {
        return this.bep$currentFolderId;
    }

    @Override
    public void bep$setCurrentFolderId(@Nullable String folderId) {
        this.bep$currentFolderId = folderId;
    }

    @Inject(
        method = {"init"},
        at = {@At("TAIL")}
    )
    private void bep$onInit(CallbackInfo ci) {
        this.bep$createButtons();
    }

    // From 1.21.11 on MultiplayerScreen declares its own refreshWidgetPositions() and never calls
    // super, so the Screen hook cannot see a resize of this screen. The method does not exist on
    // 1.21.4 to 1.21.8, where Screen does the work and ScreenRefreshWidgetPositionsMixin covers it,
    // so this injection is optional by construction.
    @Inject(
        method = {"refreshWidgetPositions"},
        at = {@At("TAIL")},
        require = 0
    )
    private void bep$onRefreshWidgetPositions(CallbackInfo ci) {
        this.bep$updateButtonPositions();
    }

    @ModifyArg(
        method = {"refresh"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/MinecraftClient;setScreen(Lnet/minecraft/client/gui/screen/Screen;)V"
        )
    )
    private Screen bep$carryFolderOverRefresh(Screen next) {
        if (next instanceof BepFolderNavigation navigation) {
            navigation.bep$setCurrentFolderId(this.bep$currentFolderId);
        }

        return next;
    }

    @Unique
    private void bep$createButtons() {
        if (BepSettings.serverFolders()) {
            this.bep$newFolderButton = (ButtonWidget)this.addDrawableChild(ButtonWidget.builder(Text.literal("+"), button -> {
                if (this.client != null) {
                    String parentId = this.bep$currentFolderId;
                    this.client.setScreen(new EditFolderScreen(GuiThemes.get(), null, parentId, () -> {
                        this.bep$refreshList();
                        this.client.setScreen((MultiplayerScreen)(Object)this);
                    }));
                }
            }).size(20, 20).tooltip(Tooltip.of(Text.literal(Lang.tr("Create new folder")))).build());
            this.bep$moveIntoFolderButton = (ButtonWidget)this.addDrawableChild(
                ButtonWidget.builder(Text.literal("\u25b6"), button -> this.bep$moveSelectedIntoFolder())
                    .size(20, 20)
                    .tooltip(Tooltip.of(Text.literal(Lang.tr("Move server to folder (cycles through folders)"))))
                    .build()
            );
            this.bep$organizeButton = (ButtonWidget)this.addDrawableChild(ButtonWidget.builder(Text.literal("\ud83d\udcc1"), button -> {
                if (this.client != null) {
                    this.client.setScreen(new ServerOrganizerScreen(GuiThemes.get(), this::bep$refreshList));
                }
            }).size(20, 20).tooltip(Tooltip.of(Text.literal(Lang.tr("Open Server Organizer")))).build());
            this.bep$updateButtonPositions();
        }
    }

    @Unique
    private void bep$refreshList() {
        if (this.serverListWidget instanceof BepServerListWidgetAccessor accessor) {
            accessor.bep$updateEntries();
        }
    }

    @Override
    public void bep$updateWidgetPositions() {
        this.bep$updateButtonPositions();
    }

    @Unique
    private void bep$updateButtonPositions() {
        int buttonY = this.height - 52;
        int leftX = 5;
        int spacing = 22;
        if (this.bep$newFolderButton != null) {
            this.bep$newFolderButton.setPosition(leftX, buttonY);
        }

        if (this.bep$moveIntoFolderButton != null) {
            this.bep$moveIntoFolderButton.setPosition(leftX + spacing, buttonY);
        }

        if (this.bep$organizeButton != null) {
            this.bep$organizeButton.setPosition(leftX + spacing * 2, buttonY);
        }
    }

    @Unique
    private void bep$moveSelectedIntoFolder() {
        if (this.serverListWidget != null) {
            Entry selected = (Entry)this.serverListWidget.getSelectedOrNull();
            if (selected != null) {
                if (!(selected instanceof BepFolderEntry)) {
                    if (selected instanceof ServerEntry serverEntry) {
                        ServerOrganizer organizer = ServerOrganizer.get();
                        if (organizer != null) {
                            String serverAddress = serverEntry.getServer().address;
                            List<ServerFolder> allFolders = organizer.getFolders();
                            if (!allFolders.isEmpty()) {
                                String currentFolderId = organizer.getServerFolder(serverAddress);
                                int currentIndex = -1;

                                for (int i = 0; i < allFolders.size(); i++) {
                                    if (allFolders.get(i).getId().equals(currentFolderId)) {
                                        currentIndex = i;
                                        break;
                                    }
                                }

                                String newFolderId;
                                if (currentFolderId == null) {
                                    newFolderId = allFolders.get(0).getId();
                                } else if (currentIndex == allFolders.size() - 1) {
                                    newFolderId = null;
                                } else {
                                    newFolderId = allFolders.get(currentIndex + 1).getId();
                                }

                                organizer.setServerFolder(serverAddress, newFolderId);
                                this.bep$refreshList();
                            }
                        }
                    }
                }
            }
        }
    }
}
