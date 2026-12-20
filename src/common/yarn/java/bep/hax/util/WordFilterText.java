package bep.hax.util;

import bep.hax.emoji.EmojiData;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import net.minecraft.text.Text;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.text.MutableText;
import net.minecraft.text.StringVisitable;
import net.minecraft.block.entity.SignText;

public final class WordFilterText {
    private static final Cache<SignText, SignText> SIGNS = Caffeine.newBuilder()
        .weakKeys()
        .maximumSize(4096L)
        .expireAfterAccess(Duration.ofSeconds(30L))
        .build();
    private static volatile int signsRevision = -1;

    private WordFilterText() {
    }

    public static Text component(WordFilter.Surface surface, Text text) {
        if (text != null && WordFilter.active(surface)) {
            String flat = text.getString();
            if (WordFilter.apply(surface, flat) == flat) {
                return text;
            } else {
                boolean[] changed = new boolean[]{false};
                MutableText mapped = EmojiData.mapStrings(text, s -> {
                    String filtered = WordFilter.apply(surface, s);
                    if (filtered != s) {
                        changed[0] = true;
                    }

                    return filtered;
                });
                return (Text)(changed[0] ? mapped : text);
            }
        } else {
            return text;
        }
    }

    public static ChatHudLine chat(ChatHudLine message) {
        Text filtered = component(WordFilter.Surface.CHAT, message.content());
        return filtered == message.content() ? message : new ChatHudLine(message.creationTick(), filtered, message.signature(), message.indicator());
    }

    // 1.21.8+ wraps chat lines before creating the ChatHudLine: the call site is
    // ChatMessages.breakRenderedChatMessageLines(StringVisitable, int, TextRenderer).
    public static StringVisitable chat(StringVisitable message) {
        if (message instanceof Text text) {
            return component(WordFilter.Surface.CHAT, text);
        }
        return message;
    }

    public static void reset() {
        SIGNS.invalidateAll();
    }

    public static SignText sign(SignText text) {
        if (text != null && WordFilter.active(WordFilter.Surface.SIGNS)) {
            int revision = WordFilter.revision();
            if (signsRevision != revision) {
                SIGNS.invalidateAll();
                signsRevision = revision;
            }

            return (SignText)SIGNS.get(text, WordFilterText::filtered);
        } else {
            return text;
        }
    }

    private static SignText filtered(SignText text) {
        Text[] messages = lines(text.getMessages(false));
        Text[] filtered = lines(text.getMessages(true));
        return messages == null && filtered == null
            ? text
            : new SignText(
                messages != null ? messages : text.getMessages(false),
                filtered != null ? filtered : text.getMessages(true),
                text.getColor(),
                text.isGlowing()
            );
    }

    private static Text[] lines(Text[] lines) {
        Text[] out = null;

        for (int i = 0; i < lines.length; i++) {
            Text line = lines[i];
            Text mapped = component(WordFilter.Surface.SIGNS, line);
            if (mapped != line) {
                if (out == null) {
                    out = (Text[])lines.clone();
                }

                out[i] = mapped;
            }
        }

        return out;
    }
}
