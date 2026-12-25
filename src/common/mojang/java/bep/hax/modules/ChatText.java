package bep.hax.modules;

import net.minecraft.util.StringUtil;
import org.apache.commons.lang3.StringUtils;

final class ChatText {
    private ChatText() {
    }

    static String normalize(String text) {
        if (text == null) {
            throw new IllegalArgumentException("Message is missing.");
        }
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            if (!StringUtil.isAllowedChatCharacter(character)) {
                throw new IllegalArgumentException("Message contains a character Minecraft does not allow.");
            }

            if (Character.isHighSurrogate(character)) {
                i++;
                if (i >= text.length() || !Character.isLowSurrogate(text.charAt(i))) {
                    throw new IllegalArgumentException("Message contains an incomplete Unicode character.");
                }
            } else if (Character.isLowSurrogate(character)) {
                throw new IllegalArgumentException("Message contains an incomplete Unicode character.");
            }
        }

        String normalized = StringUtils.normalizeSpace(text.trim());
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Message is empty.");
        }
        if (normalized.length() > 256) {
            throw new IllegalArgumentException("Message exceeds 256 characters.");
        }
        return normalized;
    }

    static String outgoing(String text) {
        String normalized = normalize(text);
        if (normalized.equals("/")) {
            throw new IllegalArgumentException("Command is empty.");
        }
        return normalized;
    }

    static String response(String text, String target) {
        String normalized = normalize(text);
        if (target == null) {
            return outgoing(normalized);
        }
        if (!target.matches("[a-zA-Z0-9_]{1,16}")) {
            throw new IllegalArgumentException("Invalid private reply target.");
        }
        return outgoing("/msg " + target + " " + normalized);
    }
}
