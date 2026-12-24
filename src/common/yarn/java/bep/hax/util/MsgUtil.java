package bep.hax.util;

import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.util.Formatting;
import net.minecraft.text.Text;

public class MsgUtil {
    public MsgUtil() {
    }

    public static String getPrefix() {
        return Formatting.DARK_GRAY + "<" + Utils.rCC() + Formatting.ITALIC + "\u2728" + Formatting.DARK_GRAY + ">";
    }

    public static String getRawPrefix() {
        return "[Bephax]";
    }

    public static String getRawPrefix(String module) {
        return "[" + module + "]";
    }

    public static String getModulePrefix(String module) {
        return Formatting.DARK_GRAY
            + "["
            + Utils.rCC()
            + Formatting.ITALIC
            + meteordevelopment.meteorclient.utils.Utils.nameToTitle(module)
            + Formatting.DARK_GRAY
            + "]";
    }

    public static void sendMsg(String msg) {
        if (MeteorClient.mc.player != null) {
            try {
                StringBuilder sb = new StringBuilder();
                MeteorClient.mc
                    .player
                    .sendMessage(Text.literal(sb.append(getPrefix()).append(' ').append(Formatting.GRAY).append(msg).toString()), false);
            } catch (Exception ignored) {
            }
        }
    }

    public static void sendModuleMsg(String msg, String module) {
        if (MeteorClient.mc.player != null) {
            try {
                StringBuilder sb = new StringBuilder();
                MeteorClient.mc
                    .player
                    .sendMessage(
                        Text.literal(sb.append(getModulePrefix(module)).append(' ').append(Formatting.GRAY).append(msg).toString()), false
                    );
            } catch (Exception ignored) {
            }
        }
    }
}
