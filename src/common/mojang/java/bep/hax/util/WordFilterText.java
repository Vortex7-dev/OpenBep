package bep.hax.util;

import bep.hax.emoji.EmojiData;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.block.entity.SignText;

public final class WordFilterText {
    private static final Cache<SignText, SignText> SIGNS = Caffeine.newBuilder()
        .weakKeys()
        .maximumSize(4096L)
        .expireAfterAccess(Duration.ofSeconds(30L))
        .build();
    private static volatile int signsRevision = -1;

    private WordFilterText() {
    }

    public static Component component(WordFilter.Surface surface, Component text) {
        if (text != null && WordFilter.active(surface)) {
            String flat = text.getString();
            if (WordFilter.apply(surface, flat) == flat) {
                return text;
            } else {
                boolean[] changed = new boolean[]{false};
                MutableComponent mapped = EmojiData.mapStrings(text, s -> {
                    String filtered = WordFilter.apply(surface, s);
                    if (filtered != s) {
                        changed[0] = true;
                    }

                    return filtered;
                });
                return (Component)(changed[0] ? mapped : text);
            }
        } else {
            return text;
        }
    }

    public static GuiMessage chat(GuiMessage message) {
        Component filtered = component(WordFilter.Surface.CHAT, message.content());
        return filtered == message.content() ? message : new GuiMessage(message.addedTime(), filtered, message.signature(), message.source(), message.tag());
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
        List<Component> messages = lines(BepCompat.signMessages(text, false));
        List<Component> filtered = lines(BepCompat.signMessages(text, true));
        return messages == null && filtered == null
            ? text
            : BepCompat.withSignMessages(
                text,
                messages != null ? messages : BepCompat.signMessages(text, false),
                filtered != null ? filtered : BepCompat.signMessages(text, true)
            );
    }

    private static List<Component> lines(List<Component> lines) {
        List<Component> out = null;

        for (int i = 0; i < lines.size(); i++) {
            Component line = lines.get(i);
            Component mapped = component(WordFilter.Surface.SIGNS, line);
            if (mapped != line) {
                if (out == null) {
                    out = new ArrayList<>(lines);
                }

                out.set(i, mapped);
            }
        }

        return out;
    }
}
