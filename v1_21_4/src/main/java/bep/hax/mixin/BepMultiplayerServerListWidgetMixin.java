package bep.hax.mixin;

import bep.hax.config.BepSettings;
import bep.hax.serverlist.ServerFolder;
import bep.hax.serverlist.ServerMetadata;
import bep.hax.serverlist.ServerOrganizer;
import bep.hax.serverlist.SortableEntryData;
import bep.hax.serverlist.gui.BepFolderEntry;
import bep.hax.serverlist.gui.BepFolderNavigation;
import bep.hax.serverlist.gui.BepServerListWidgetAccessor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerServerListWidget;
import net.minecraft.client.gui.widget.AlwaysSelectedEntryListWidget;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerServerListWidget.LanServerEntry;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerServerListWidget.ServerEntry;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({MultiplayerServerListWidget.class})
public abstract class BepMultiplayerServerListWidgetMixin extends AlwaysSelectedEntryListWidget<MultiplayerServerListWidget.Entry> implements BepServerListWidgetAccessor {
    @Shadow
    @Final
    private MultiplayerScreen screen;
    @Shadow
    @Final
    private List<ServerEntry> servers;
    @Shadow
    @Final
    private MultiplayerServerListWidget.Entry scanningEntry;
    @Shadow
    @Final
    private List<LanServerEntry> lanServers;
    @Unique
    @Nullable
    private ServerFolder bep$currentFolder = null;
    @Unique
    @NotNull
    private final List<MultiplayerServerListWidget.Entry> bep$currentEntries = new ArrayList<>();
    @Unique
    private final Map<String, BepFolderEntry> bep$folderEntries = new HashMap<>();

    @Shadow
    protected abstract void updateEntries();

    public BepMultiplayerServerListWidgetMixin(MinecraftClient client, int width, int height, int y, int itemHeight) {
        super(client, width, height, y, itemHeight);
    }

    @NotNull
    @Override
    public List<MultiplayerServerListWidget.Entry> bep$getCurrentEntries() {
        return this.bep$currentEntries;
    }

    @Override
    public void bep$setCurrentFolder(@Nullable ServerFolder folder) {
        if (this.screen instanceof BepFolderNavigation navigation) {
            navigation.bep$setCurrentFolderId(folder == null ? null : folder.getId());
        }

        this.setSelected(null);
        this.updateEntries();
    }

    @Override
    public void bep$updateEntries() {
        this.updateEntries();
    }

    @Override
    public void bep$swapEntries(int i, int j) {
        if (i >= 0 && j >= 0 && i < this.bep$currentEntries.size() && j < this.bep$currentEntries.size()) {
            Collections.swap(this.bep$currentEntries, i, j);
            ServerOrganizer organizer = ServerOrganizer.get();
            if (organizer != null) {
                this.bep$persistCurrentOrder(organizer);
            }

            this.updateEntries();
            if (j >= 0 && j < this.children().size()) {
                this.setSelected((MultiplayerServerListWidget.Entry)this.children().get(j));
                // 1.21.8 has no scrollTo(Entry): ensureVisible does the same job.
                this.ensureVisible((MultiplayerServerListWidget.Entry)this.getSelectedOrNull());
            }
        }
    }

    @Inject(
        method = {"updateEntries"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bep$onUpdateEntries(CallbackInfo ci) {
        this.bep$currentEntries.clear();
        this.bep$folderEntries.clear();
        ServerOrganizer organizer = ServerOrganizer.get();
        if (organizer != null && BepSettings.serverFolders()) {
            this.bep$currentFolder = this.bep$resolveCurrentFolder(organizer);
            Map<String, ServerEntry> serverEntryMap = new HashMap<>();

            for (ServerEntry entry : this.servers) {
                ServerInfo info = entry.getServer();
                if (info != null) {
                    serverEntryMap.put(info.address.toLowerCase(), entry);
                }
            }

            if (this.bep$currentFolder == null) {
                this.bep$buildRootEntries(organizer, serverEntryMap);
            } else {
                this.bep$buildFolderEntries(organizer, serverEntryMap);
            }

            MultiplayerServerListWidget.Entry previouslySelected = (MultiplayerServerListWidget.Entry)this.getSelectedOrNull();
            List<MultiplayerServerListWidget.Entry> entries = new ArrayList<>(this.bep$currentEntries);
            entries.add(this.scanningEntry);
            entries.addAll(this.lanServers);
            this.replaceEntries(entries);
            if (previouslySelected != null) {
                MultiplayerServerListWidget.Entry restored = null;

                for (MultiplayerServerListWidget.Entry entryx : entries) {
                    if (bep$sameEntry(entryx, previouslySelected)) {
                        restored = entryx;
                        break;
                    }
                }

                this.setSelected(restored);
            }

            if (this.getSelectedOrNull() == null) {
                this.setScrollY(0.0);
            }

            ci.cancel();
        } else {
            this.bep$currentFolder = null;
        }
    }

    @Unique
    @Nullable
    private ServerFolder bep$resolveCurrentFolder(ServerOrganizer organizer) {
        if (this.screen instanceof BepFolderNavigation navigation) {
            ServerFolder folder = organizer.getFolder(navigation.bep$getCurrentFolderId());
            if (folder == null) {
                navigation.bep$setCurrentFolderId(null);
            }

            return folder;
        } else {
            return null;
        }
    }

    @Unique
    private static boolean bep$sameEntry(MultiplayerServerListWidget.Entry a, MultiplayerServerListWidget.Entry b) {
        if (a instanceof ServerEntry serverA && b instanceof ServerEntry serverB) {
            return serverA.getServer() == serverB.getServer();
        } else {
            return a instanceof BepFolderEntry folderA && b instanceof BepFolderEntry folderB
                ? folderA.getFolder().getId().equals(folderB.getFolder().getId())
                : a == b;
        }
    }

    @Unique
    private void bep$buildRootEntries(ServerOrganizer organizer, Map<String, ServerEntry> serverEntryMap) {
        List<SortableEntryData> allEntries = new ArrayList<>();
        int vanillaIndex = 0;

        for (ServerEntry serverEntry : this.servers) {
            ServerInfo info = serverEntry.getServer();
            if (info == null) {
                vanillaIndex++;
            } else {
                ServerMetadata meta = organizer.getMetadata(info.address);
                if (meta == null || meta.getFolderId() == null) {
                    int sortOrder;
                    if (meta != null) {
                        sortOrder = meta.getSortOrder();
                    } else {
                        sortOrder = vanillaIndex;
                    }

                    allEntries.add(new SortableEntryData(serverEntry, sortOrder, info.address.toLowerCase()));
                }

                vanillaIndex++;
            }
        }

        for (ServerFolder folder : organizer.getRootFolders()) {
            BepFolderEntry folderEntry = new BepFolderEntry(this.screen, folder);
            this.bep$populateFolderEntry(folderEntry, organizer, serverEntryMap);
            this.bep$folderEntries.put(folder.getId(), folderEntry);
            int folderOrder = folder.getSortOrder();
            allEntries.add(new SortableEntryData(folderEntry, folderOrder, folder.getId()));
        }

        allEntries.sort(Comparator.comparingInt(e -> e.sortOrder));
        boolean needsReindex = this.bep$needsReindex(allEntries);
        if (needsReindex) {
            int order = 0;

            for (SortableEntryData se : allEntries) {
                se.sortOrder = order++;
                if (se.entry instanceof BepFolderEntry fe) {
                    fe.getFolder().setSortOrder(se.sortOrder);
                } else if (se.entry instanceof ServerEntry) {
                    ServerMetadata meta = organizer.getOrCreateMetadata(se.id);
                    meta.setSortOrder(se.sortOrder);
                }
            }

            organizer.save();
        }

        Map<String, Integer> implicitOrders = new HashMap<>();

        for (SortableEntryData sex : allEntries) {
            this.bep$currentEntries.add(sex.entry);
            if (sex.entry instanceof ServerEntry && organizer.getMetadata(sex.id) == null) {
                implicitOrders.put(sex.id, sex.sortOrder);
            }
        }

        organizer.setImplicitRootOrders(implicitOrders);
    }

    @Unique
    private void bep$buildFolderEntries(ServerOrganizer organizer, Map<String, ServerEntry> serverEntryMap) {
        String currentFolderId = this.bep$currentFolder.getId();
        List<SortableEntryData> allEntries = new ArrayList<>();
        Set<String> serversInFolderSet = new HashSet<>();

        for (String addr : organizer.getServersInFolder(currentFolderId)) {
            serversInFolderSet.add(addr.toLowerCase());
        }

        int vanillaIndex = 0;

        for (ServerEntry serverEntry : this.servers) {
            ServerInfo info = serverEntry.getServer();
            if (info != null && serversInFolderSet.contains(info.address.toLowerCase())) {
                ServerMetadata meta = organizer.getMetadata(info.address);
                int sortOrder;
                if (meta != null) {
                    sortOrder = meta.getSortOrder();
                } else {
                    sortOrder = vanillaIndex;
                }

                allEntries.add(new SortableEntryData(serverEntry, sortOrder, info.address.toLowerCase()));
            }

            vanillaIndex++;
        }

        for (ServerFolder childFolder : organizer.getChildFolders(currentFolderId)) {
            BepFolderEntry folderEntry = new BepFolderEntry(this.screen, childFolder);
            this.bep$populateFolderEntry(folderEntry, organizer, serverEntryMap);
            this.bep$folderEntries.put(childFolder.getId(), folderEntry);
            allEntries.add(new SortableEntryData(folderEntry, childFolder.getSortOrder(), childFolder.getId()));
        }

        allEntries.sort(Comparator.comparingInt(e -> e.sortOrder));
        boolean needsReindex = this.bep$needsReindex(allEntries);
        if (needsReindex) {
            int order = 0;

            for (SortableEntryData se : allEntries) {
                se.sortOrder = order++;
                if (se.entry instanceof BepFolderEntry fe) {
                    fe.getFolder().setSortOrder(se.sortOrder);
                } else if (se.entry instanceof ServerEntry) {
                    ServerMetadata meta = organizer.getOrCreateMetadata(se.id);
                    meta.setFolderId(currentFolderId);
                    meta.setSortOrder(se.sortOrder);
                }
            }

            organizer.save();
        }

        for (SortableEntryData sex : allEntries) {
            this.bep$currentEntries.add(sex.entry);
        }
    }

    @Unique
    private boolean bep$needsReindex(List<SortableEntryData> entries) {
        Set<Integer> usedOrders = new HashSet<>();

        for (SortableEntryData se : entries) {
            if (se.sortOrder == Integer.MAX_VALUE || !usedOrders.add(se.sortOrder)) {
                return true;
            }
        }

        return false;
    }

    @Unique
    private void bep$persistCurrentOrder(ServerOrganizer organizer) {
        int order = 0;

        for (MultiplayerServerListWidget.Entry entry : this.bep$currentEntries) {
            if (entry instanceof BepFolderEntry fe) {
                fe.getFolder().setSortOrder(order);
            } else if (entry instanceof ServerEntry se) {
                ServerInfo info = se.getServer();
                if (info != null) {
                    ServerMetadata meta = organizer.getOrCreateMetadata(info.address);
                    meta.setSortOrder(order);
                }
            }

            order++;
        }

        organizer.save();
    }

    @Unique
    private void bep$populateFolderEntry(BepFolderEntry folderEntry, ServerOrganizer organizer, Map<String, ServerEntry> serverEntryMap) {
        String folderId = folderEntry.getFolder().getId();

        for (String serverAddress : organizer.getServersInFolder(folderId)) {
            ServerEntry serverEntry = serverEntryMap.get(serverAddress.toLowerCase());
            if (serverEntry != null) {
                folderEntry.addEntry(serverEntry);
            }
        }
    }

    public void swapEntriesOnPositions(int pos1, int pos2) {
        // 1.21.8 has no super.swapEntriesOnPositions: the mod's own swap covers both cases.
        this.bep$swapEntries(pos1, pos2);
    }
}
