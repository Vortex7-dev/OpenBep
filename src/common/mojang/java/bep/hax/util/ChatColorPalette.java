package bep.hax.util;

import net.minecraft.ChatFormatting;

/**
 * Minecraft 26.2 removed the colour helpers from {@link ChatFormatting}, so the
 * classic 16-colour palette is reproduced here.
 */
public final class ChatColorPalette {
    private static final int[] COLORS = {
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA,
            0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF,
            0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
    };

    private ChatColorPalette() {
    }

    public static boolean isColor(ChatFormatting formatting) {
        return formatting != null && formatting.ordinal() < COLORS.length;
    }

    public static Integer getColor(ChatFormatting formatting) {
        return isColor(formatting) ? COLORS[formatting.ordinal()] : null;
    }
}
