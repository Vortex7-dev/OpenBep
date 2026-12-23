package bep.hax.util;

import java.util.regex.Pattern;

public final class ChatSenderParser {
    private static final Pattern FORMATTING = Pattern.compile("\u00a7[0-9a-fk-or]");
    private static final Pattern PLAYER_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    private ChatSenderParser() {
    }

    public static String sender(String message) {
        String cleaned = FORMATTING.matcher(message).replaceAll("").strip();
        if (cleaned.startsWith("<")) {
            int end = cleaned.indexOf(62);
            return end < 0 ? null : name(cleaned.substring(1, end));
        } else {
            int whispers = cleaned.indexOf(" whispers: ");
            if (whispers >= 0 && !cleaned.substring(0, whispers).contains(": ")) {
                return name(cleaned.substring(0, whispers));
            } else {
                int colon = cleaned.indexOf(": ");
                return colon > 0 ? name(cleaned.substring(0, colon)) : null;
            }
        }
    }

    private static String name(String header) {
        String[] parts = header.strip().split(" ");
        String name = parts[parts.length - 1].replaceAll("[<>\\[\\]]", "");
        return PLAYER_NAME.matcher(name).matches() ? name : null;
    }
}
