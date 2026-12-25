package bep.hax.serverlist;

import bep.hax.util.BepCompat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Map.Entry;
import meteordevelopment.meteorclient.systems.System;
import meteordevelopment.meteorclient.systems.Systems;
import meteordevelopment.meteorclient.utils.misc.NbtUtils;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.client.network.ServerInfo;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class ServerOrganizer extends System<ServerOrganizer> {
    private final List<ServerFolder> folders = new ArrayList<>();
    private final Map<String, ServerMetadata> serverMetadata = new HashMap<>();
    private final Map<String, Integer> implicitRootOrders = new HashMap<>();

    public ServerOrganizer() {
        super("server-organizer");
    }

    public static ServerOrganizer get() {
        return (ServerOrganizer)Systems.get(ServerOrganizer.class);
    }

    public ServerFolder createFolder(String name, @Nullable String parentId) {
        ServerFolder folder = new ServerFolder(name);
        folder.setParentId(parentId);
        int maxOrder = this.getMaxSortOrderForParent(parentId);
        folder.setSortOrder(maxOrder + 1);
        this.folders.add(folder);
        this.save();
        return folder;
    }

    private int getMaxSortOrderForParent(@Nullable String parentId) {
        int max = -1;

        for (ServerFolder f : this.folders) {
            if (parentId == null && f.getParentId() == null || parentId != null && parentId.equals(f.getParentId())) {
                max = Math.max(max, f.getSortOrder());
            }
        }

        for (ServerMetadata meta : this.serverMetadata.values()) {
            if (parentId == null && meta.getFolderId() == null || parentId != null && parentId.equals(meta.getFolderId())) {
                max = Math.max(max, meta.getSortOrder());
            }
        }

        return max;
    }

    public boolean removeFolder(String folderId) {
        ServerFolder folder = this.getFolder(folderId);
        if (folder == null) {
            return false;
        } else {
            for (ServerMetadata meta : this.serverMetadata.values()) {
                if (folderId.equals(meta.getFolderId())) {
                    meta.setFolderId(null);
                }
            }

            String parentId = folder.getParentId();

            for (ServerFolder child : this.folders) {
                if (folderId.equals(child.getParentId())) {
                    child.setParentId(parentId);
                }
            }

            this.folders.remove(folder);
            this.save();
            return true;
        }
    }

    @Nullable
    public ServerFolder getFolder(String folderId) {
        if (folderId == null) {
            return null;
        } else {
            for (ServerFolder folder : this.folders) {
                if (folder.getId().equals(folderId)) {
                    return folder;
                }
            }

            return null;
        }
    }

    public List<ServerFolder> getFolders() {
        return Collections.unmodifiableList(this.folders);
    }

    public List<ServerFolder> getRootFolders() {
        List<ServerFolder> roots = new ArrayList<>();

        for (ServerFolder folder : this.folders) {
            if (folder.getParentId() == null) {
                roots.add(folder);
            }
        }

        return roots;
    }

    public List<ServerFolder> getChildFolders(String parentId) {
        List<ServerFolder> children = new ArrayList<>();

        for (ServerFolder folder : this.folders) {
            if (Objects.equals(folder.getParentId(), parentId)) {
                children.add(folder);
            }
        }

        return children;
    }

    @NotNull
    public ServerMetadata getOrCreateMetadata(String serverAddress) {
        String key = serverAddress.toLowerCase();
        ServerMetadata meta = this.serverMetadata.get(key);
        if (meta == null) {
            meta = new ServerMetadata(serverAddress);
            Integer implicit = this.implicitRootOrders.remove(key);
            if (implicit != null) {
                meta.setSortOrder(implicit);
            } else {
                int max = this.getMaxSortOrderForParent(null);

                for (int order : this.implicitRootOrders.values()) {
                    max = Math.max(max, order);
                }

                meta.setSortOrder(max + 1);
            }

            this.serverMetadata.put(key, meta);
        }

        return meta;
    }

    public void setImplicitRootOrders(Map<String, Integer> orders) {
        this.implicitRootOrders.clear();
        this.implicitRootOrders.putAll(orders);
    }

    public void moveImplicitRootOrder(String fromAddress, String toAddress) {
        Integer order = this.implicitRootOrders.remove(fromAddress.toLowerCase());
        if (order != null) {
            this.implicitRootOrders.put(toAddress.toLowerCase(), order);
        }
    }

    @Nullable
    public ServerMetadata getMetadata(String serverAddress) {
        return this.serverMetadata.get(serverAddress.toLowerCase());
    }

    public void setDisplayName(String serverAddress, @Nullable String displayName) {
        ServerMetadata meta = this.getOrCreateMetadata(serverAddress);
        meta.setDisplayName(displayName);
        this.save();
    }

    @Nullable
    public String getDisplayName(String serverAddress) {
        ServerMetadata meta = this.getMetadata(serverAddress);
        return meta != null ? meta.getDisplayName() : null;
    }

    @Nullable
    public String getDisplayName(ServerInfo serverInfo) {
        return serverInfo == null ? null : this.getDisplayName(serverInfo.address);
    }

    public void setServerFolder(String serverAddress, @Nullable String folderId) {
        ServerMetadata meta = this.getOrCreateMetadata(serverAddress);
        if (!Objects.equals(meta.getFolderId(), folderId)) {
            meta.setSortOrder(this.getMaxSortOrderForParent(folderId) + 1);
            meta.setFolderId(folderId);
        }

        this.save();
    }

    @Nullable
    public String getServerFolder(String serverAddress) {
        ServerMetadata meta = this.getMetadata(serverAddress);
        return meta != null ? meta.getFolderId() : null;
    }

    public List<String> getServersInFolder(@Nullable String folderId) {
        List<String> servers = new ArrayList<>();

        for (Entry<String, ServerMetadata> entry : this.serverMetadata.entrySet()) {
            if (Objects.equals(entry.getValue().getFolderId(), folderId)) {
                servers.add(entry.getKey());
            }
        }

        return servers;
    }

    public void removeServerMetadata(String serverAddress) {
        this.serverMetadata.remove(serverAddress.toLowerCase());
        this.save();
    }

    public String getFolderPath(String folderId) {
        StringBuilder path = new StringBuilder();
        List<String> pathParts = new ArrayList<>();
        Set<String> visited = new HashSet<>();

        while (folderId != null && visited.add(folderId)) {
            ServerFolder folder = this.getFolder(folderId);
            if (folder == null) {
                break;
            }

            pathParts.add(0, folder.getName());
            folderId = folder.getParentId();
        }

        for (String part : pathParts) {
            path.append(part).append("/");
        }

        return path.toString();
    }

    public NbtCompound toTag() {
        NbtCompound tag = new NbtCompound();
        tag.put("folders", NbtUtils.listToTag(this.folders));
        tag.put("serverMetadata", NbtUtils.listToTag(this.serverMetadata.values()));
        return tag;
    }

    public ServerOrganizer fromTag(NbtCompound tag) {
        this.folders.clear();
        this.serverMetadata.clear();

        for (NbtElement element : BepCompat.nbtListOrEmpty(tag, "folders")) {
            if (element instanceof NbtCompound folderTag) {
                this.folders.add(new ServerFolder(folderTag));
            }
        }

        Collections.sort(this.folders);

        for (NbtElement elementx : BepCompat.nbtListOrEmpty(tag, "serverMetadata")) {
            if (elementx instanceof NbtCompound metaTag) {
                ServerMetadata meta = new ServerMetadata(metaTag);
                this.serverMetadata.put(meta.getServerAddress(), meta);
            }
        }

        return this;
    }
}
