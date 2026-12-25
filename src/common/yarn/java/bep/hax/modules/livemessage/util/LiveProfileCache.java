package bep.hax.modules.livemessage.util;

import bep.hax.modules.livemessage.LiveMessage;
import bep.hax.modules.livemessage.gui.LivemessageGui;
import bep.hax.util.BepCompat;
import com.mojang.authlib.GameProfile;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;

public class LiveProfileCache {
    public static Map<UUID, LiveProfileCache.LiveProfile> cachedProfiles = new ConcurrentHashMap<>();
    public static Map<String, UUID> cachedNames = new ConcurrentHashMap<>();
    public static Set<UUID> badUUIDs = ConcurrentHashMap.newKeySet();
    public static Set<String> badNames = ConcurrentHashMap.newKeySet();
    private static final Pattern usernamePattern = Pattern.compile("^\\w{3,16}$");

    public LiveProfileCache() {
    }

    private static LiveProfileCache.LiveProfile banUUID(UUID uuid) {
        badUUIDs.add(uuid);
        return null;
    }

    private static LiveProfileCache.LiveProfile banName(String name) {
        badNames.add(name);
        return null;
    }

    private static UUID getUUIDFromTab(String username) {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.getNetworkHandler() == null) {
                return null;
            }

            for (PlayerListEntry entry : mc.getNetworkHandler().getPlayerList()) {
                GameProfile profile = entry.getProfile();
                if (BepCompat.profileName(profile).equals(username)) {
                    return BepCompat.profileId(profile);
                }
            }
        } catch (Exception tabError) {
            LiveMessage.LOG.error("Failed to get UUID from tab list for username: {}", username, tabError);
        }

        return null;
    }

    private static String getUsernameFromTab(UUID uuid) {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.getNetworkHandler() == null) {
                return null;
            }

            PlayerListEntry entry = mc.getNetworkHandler().getPlayerListEntry(uuid);
            if (entry != null) {
                return BepCompat.profileName(entry.getProfile());
            }
        } catch (Exception tabError) {
            LiveMessage.LOG.error("Failed to get username from tab list for UUID: {}", uuid, tabError);
        }

        return null;
    }

    public static LiveProfileCache.LiveProfile getLiveprofileFromUUID(UUID uuid, boolean weak) {
        if (cachedProfiles.containsKey(uuid)) {
            return cachedProfiles.get(uuid);
        } else if (badUUIDs.contains(uuid)) {
            return null;
        } else {
            LivemessageUtil.ChatSettings chatSettings = LivemessageUtil.getChatSettings(uuid);
            LiveProfileCache.LiveProfile liveProfile = new LiveProfileCache.LiveProfile();
            liveProfile.uuid = uuid;
            liveProfile.username = getUsernameFromTab(uuid);
            if (liveProfile.username == null && chatSettings.lastName != null) {
                liveProfile.username = chatSettings.lastName;
            }

            if (liveProfile.username == null) {
                return banUUID(uuid);
            } else {
                UUID offlineUuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + liveProfile.username.toLowerCase(Locale.ROOT)).getBytes());
                if (!uuid.equals(offlineUuid) && cachedProfiles.containsKey(offlineUuid)) {
                    LiveMessage.LOG.info("Merging offline UUID {} with real UUID {} for player {}", offlineUuid, uuid, liveProfile.username);
                    mergeMessageHistories(offlineUuid, uuid);
                    int offlineIndex = LivemessageGui.recentChats.indexOf(offlineUuid);
                    if (offlineIndex >= 0) {
                        LivemessageGui.recentChats.set(offlineIndex, uuid);
                    }

                    int chatsIndex = LivemessageGui.chats.indexOf(offlineUuid);
                    if (chatsIndex >= 0) {
                        LivemessageGui.chats.remove(chatsIndex);
                        if (!LivemessageGui.chats.contains(uuid)) {
                            LivemessageGui.chats.add(uuid);
                            Collections.sort(LivemessageGui.chats);
                        }
                    }

                    Integer offlineUnreads = LivemessageGui.unreadMessages.get(offlineUuid);
                    if (offlineUnreads != null && offlineUnreads > 0) {
                        int currentUnreads = LivemessageGui.unreadMessages.getOrDefault(uuid, 0);
                        LivemessageGui.unreadMessages.put(uuid, currentUnreads + offlineUnreads);
                        LivemessageGui.unreadMessages.remove(offlineUuid);
                    }

                    cachedProfiles.remove(offlineUuid);
                    cachedNames.remove(liveProfile.username.toLowerCase(Locale.ROOT));
                }

                if (!liveProfile.username.equals(chatSettings.lastName)) {
                    chatSettings.lastName = liveProfile.username;
                    LivemessageUtil.saveChatSettings(liveProfile.uuid, chatSettings);
                }

                cachedNames.put(liveProfile.username.toLowerCase(Locale.ROOT), uuid);
                cachedProfiles.put(uuid, liveProfile);
                return liveProfile;
            }
        }
    }

    private static void mergeMessageHistories(UUID offlineUuid, UUID realUuid) {
        File offlineFile = LivemessageUtil.MESSAGES_FOLDER.resolve(offlineUuid.toString() + ".jsonl").toFile();
        File realFile = LivemessageUtil.MESSAGES_FOLDER.resolve(realUuid.toString() + ".jsonl").toFile();
        if (offlineFile.exists()) {
            try {
                List<String> offlineMessages = new ArrayList<>();
                BufferedReader reader = new BufferedReader(new FileReader(offlineFile));

                String line;
                try {
                    while ((line = reader.readLine()) != null) {
                        offlineMessages.add(line);
                    }
                } catch (Throwable failure) {
                    try {
                        reader.close();
                    } catch (Throwable suppressed) {
                        failure.addSuppressed(suppressed);
                    }

                    throw failure;
                }

                reader.close();
                if (!offlineMessages.isEmpty()) {
                    try (FileWriter writer = new FileWriter(realFile, true)) {
                        for (String msg : offlineMessages) {
                            writer.write(msg + "\n");
                        }
                    }

                    LiveMessage.LOG.info("Merged {} messages from offline UUID to real UUID", offlineMessages.size());
                }

                offlineFile.delete();
                File offlineSettings = LivemessageUtil.SETTINGS_FOLDER.resolve(offlineUuid.toString() + ".json").toFile();
                if (offlineSettings.exists()) {
                    offlineSettings.delete();
                }
            } catch (Exception mergeError) {
                LiveMessage.LOG.error("Failed to merge message histories", mergeError);
            }
        }
    }

    public static LiveProfileCache.LiveProfile getLiveprofileFromName(String username) {
        username = username.toLowerCase(Locale.ROOT);
        if (cachedNames.containsKey(username)) {
            return cachedProfiles.get(cachedNames.get(username));
        } else if (badNames.contains(username)) {
            return null;
        } else if (!username.matches(usernamePattern.pattern())) {
            return banName(username);
        } else {
            UUID uuid = getUUIDFromTab(username);
            if (uuid == null) {
                File[] settingsFiles = LivemessageUtil.SETTINGS_FOLDER.toFile().listFiles();
                if (settingsFiles != null) {
                    for (File file : settingsFiles) {
                        if (file.getName().endsWith(".json")) {
                            try {
                                UUID savedUuid = UUID.fromString(file.getName().substring(0, 36));
                                LivemessageUtil.ChatSettings settings = LivemessageUtil.getChatSettings(savedUuid);
                                if (settings.lastName != null && settings.lastName.equalsIgnoreCase(username)) {
                                    uuid = savedUuid;
                                    LiveMessage.LOG.info("Found saved UUID for offline player: {} -> {}", username, savedUuid);
                                    break;
                                }
                            } catch (Exception ignored) {
                            }
                        }
                    }
                }
            }

            if (uuid == null) {
                File[] messageFiles = LivemessageUtil.MESSAGES_FOLDER.toFile().listFiles();
                if (messageFiles != null) {
                    for (File filex : messageFiles) {
                        if (filex.getName().endsWith(".jsonl")) {
                            try {
                                UUID savedUuid = UUID.fromString(filex.getName().substring(0, 36));
                                LivemessageUtil.ChatSettings settings = LivemessageUtil.getChatSettings(savedUuid);
                                if (settings.lastName != null && settings.lastName.equalsIgnoreCase(username)) {
                                    uuid = savedUuid;
                                    LiveMessage.LOG.info("Found UUID from message history for offline player: {} -> {}", username, savedUuid);
                                    break;
                                }
                            } catch (Exception ignored) {
                            }
                        }
                    }
                }
            }

            if (uuid == null) {
                uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes());
                LiveMessage.LOG.warn("Player {} not found in tab list or saved data - using offline UUID: {}", username, uuid);
                LiveProfileCache.LiveProfile offlineProfile = new LiveProfileCache.LiveProfile();
                offlineProfile.uuid = uuid;
                offlineProfile.username = username;
                LivemessageUtil.ChatSettings settings = new LivemessageUtil.ChatSettings();
                settings.lastName = username;
                LivemessageUtil.saveChatSettings(uuid, settings);
                cachedNames.put(username, uuid);
                cachedProfiles.put(uuid, offlineProfile);
                return offlineProfile;
            } else {
                return getLiveprofileFromUUID(uuid, false);
            }
        }
    }

    public static class LiveProfile {
        public UUID uuid;
        public String username;

        public LiveProfile() {
        }
    }
}
