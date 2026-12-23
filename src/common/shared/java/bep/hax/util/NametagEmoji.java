package bep.hax.util;

import java.util.UUID;

public final class NametagEmoji {
    private NametagEmoji() {
    }

    public static String suffixFor(UUID uuid) {
        if (uuid == null) {
            return "";
        }
        return DektoOwner.is(uuid) ? " \ud83d\udc41" : "";
    }
}
