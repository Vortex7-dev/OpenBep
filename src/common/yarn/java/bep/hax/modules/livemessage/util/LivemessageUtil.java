package bep.hax.modules.livemessage.util;

import bep.hax.modules.livemessage.LiveMessage;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.stream.JsonReader;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;

public class LivemessageUtil {
    public static final Path LIVEMESSAGE_FOLDER = MeteorClient.FOLDER.toPath().resolve("livemessage");
    public static final Path MESSAGES_FOLDER = LIVEMESSAGE_FOLDER.resolve("messages");
    public static final Path SETTINGS_FOLDER = LIVEMESSAGE_FOLDER.resolve("settings");
    public static final Path PATTERNS_FOLDER = LIVEMESSAGE_FOLDER.resolve("patterns");
    public static final List<Pattern> FROM_PATTERNS = new ArrayList<>(
        Arrays.asList(
            Pattern.compile("^From (\\w{3,16}): (.*)"),
            Pattern.compile("^from (\\w{3,16}): (.*)"),
            Pattern.compile("^(\\w{3,16}) whispers: (.*)"),
            Pattern.compile("^\\[(\\w{3,16}) -> me\\] (.*)"),
            Pattern.compile("^(\\w{3,16}) whispers to you: (.*)")
        )
    );
    public static final List<Pattern> TO_PATTERNS = new ArrayList<>(
        Arrays.asList(
            Pattern.compile("^To (\\w{3,16}): (.*)"),
            Pattern.compile("^to (\\w{3,16}): (.*)"),
            Pattern.compile("^\\[me -> (\\w{3,16})\\] (.*)"),
            Pattern.compile("^You whisper to (\\w{3,16}): (.*)")
        )
    );
    private static final int DEFAULT_FROM_COUNT = FROM_PATTERNS.size();
    private static final int DEFAULT_TO_COUNT = TO_PATTERNS.size();

    public LivemessageUtil() {
    }

    public static void initDirs() {
        try {
            Files.createDirectories(LIVEMESSAGE_FOLDER);
            Files.createDirectories(MESSAGES_FOLDER);
            Files.createDirectories(SETTINGS_FOLDER);
            Files.createDirectories(PATTERNS_FOLDER);
            File toPatterns = PATTERNS_FOLDER.resolve("toPatterns.txt").toFile();
            if (!toPatterns.exists()) {
                toPatterns.createNewFile();
            }

            File fromPatterns = PATTERNS_FOLDER.resolve("fromPatterns.txt").toFile();
            if (!fromPatterns.exists()) {
                fromPatterns.createNewFile();
            }
        } catch (IOException initError) {
            LiveMessage.LOG.error("Failed to initialize Livemessage directories", initError);
        }
    }

    public static void initFolders() {
        initDirs();
        loadPatterns();
    }

    public static void loadPatterns() {
        FROM_PATTERNS.subList(DEFAULT_FROM_COUNT, FROM_PATTERNS.size()).clear();
        TO_PATTERNS.subList(DEFAULT_TO_COUNT, TO_PATTERNS.size()).clear();
        int toPatternCount = 0;

        try (BufferedReader reader = new BufferedReader(new FileReader(PATTERNS_FOLDER.resolve("toPatterns.txt").toFile()))) {
            int lineNum = 0;

            String line;
            while ((line = reader.readLine()) != null) {
                lineNum++;
                if (!line.trim().isEmpty()) {
                    try {
                        TO_PATTERNS.add(Pattern.compile(line));
                        toPatternCount++;
                    } catch (Exception patternError) {
                        LiveMessage.LOG.error("Invalid TO pattern on line {}: '{}' - {}", lineNum, line, patternError.getMessage());
                    }
                }
            }
        } catch (IOException toPatternsError) {
            LiveMessage.LOG.error("Failed to load TO patterns file", toPatternsError);
        }

        int fromPatternCount = 0;

        try (BufferedReader reader = new BufferedReader(new FileReader(PATTERNS_FOLDER.resolve("fromPatterns.txt").toFile()))) {
            int lineNum = 0;

            String line;
            while ((line = reader.readLine()) != null) {
                lineNum++;
                if (!line.trim().isEmpty()) {
                    try {
                        FROM_PATTERNS.add(Pattern.compile(line));
                        fromPatternCount++;
                    } catch (Exception patternError) {
                        LiveMessage.LOG.error("Invalid FROM pattern on line {}: '{}' - {}", lineNum, line, patternError.getMessage());
                    }
                }
            }
        } catch (IOException fromPatternsError) {
            LiveMessage.LOG.error("Failed to load FROM patterns file", fromPatternsError);
        }

        if (toPatternCount > 0 || fromPatternCount > 0) {
            LiveMessage.LOG.info("Loaded {} custom TO patterns and {} custom FROM patterns", toPatternCount, fromPatternCount);
        }
    }

    public static LivemessageUtil.ChatSettings getChatSettings(UUID uuid) {
        try {
            Gson gson = new Gson();
            JsonReader reader = new JsonReader(new FileReader(SETTINGS_FOLDER.resolve(uuid.toString() + ".json").toFile()));

            LivemessageUtil.ChatSettings settings;
            try {
                settings = (LivemessageUtil.ChatSettings)gson.fromJson(reader, LivemessageUtil.ChatSettings.class);
            } catch (Throwable readError) {
                try {
                    reader.close();
                } catch (Throwable closeError) {
                    readError.addSuppressed(closeError);
                }

                throw readError;
            }

            reader.close();
            return settings;
        } catch (Exception settingsError) {
            return new LivemessageUtil.ChatSettings();
        }
    }

    public static void saveChatSettings(UUID uuid, LivemessageUtil.ChatSettings chatSettings) {
        try (Writer writer = new FileWriter(SETTINGS_FOLDER.resolve(uuid.toString() + ".json").toFile())) {
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            gson.toJson(chatSettings, writer);
        } catch (IOException saveError) {
            LiveMessage.LOG.error("Failed to save chat settings for UUID: {}", uuid, saveError);
        }
    }

    public static boolean checkOnlineStatus(UUID uuid) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getNetworkHandler() == null) {
            return false;
        } else {
            PlayerListEntry entry = mc.getNetworkHandler().getPlayerListEntry(uuid);
            return entry != null;
        }
    }

    public static class ChatSettings {
        public int customColor = 0;
        public String lastName;

        public ChatSettings() {
        }
    }
}
