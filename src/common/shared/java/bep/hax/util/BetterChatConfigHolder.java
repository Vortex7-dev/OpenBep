package bep.hax.util;

import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.BetterChat;

public class BetterChatConfigHolder {
    private static Setting<Boolean> customFontSetting;
    private static Setting<BetterChatConfigHolder.ChatAnimation> animationSetting;
    private static Setting<Double> animationDurationSetting;
    private static Setting<Boolean> noChatBackgroundSetting;

    public BetterChatConfigHolder() {
    }

    public static void setCustomFontSetting(Setting<Boolean> setting) {
        customFontSetting = setting;
    }

    public static void setNoChatBackgroundSetting(Setting<Boolean> setting) {
        noChatBackgroundSetting = setting;
    }

    public static boolean noChatBackground() {
        if (noChatBackgroundSetting != null && (Boolean)noChatBackgroundSetting.get()) {
            BetterChat betterChat = (BetterChat)Modules.get().get(BetterChat.class);
            return betterChat != null && betterChat.isActive();
        } else {
            return false;
        }
    }

    public static void setAnimationSetting(Setting<BetterChatConfigHolder.ChatAnimation> setting) {
        animationSetting = setting;
    }

    public static void setAnimationDurationSetting(Setting<Double> setting) {
        animationDurationSetting = setting;
    }

    public static boolean useCustomFont() {
        if (customFontSetting != null && (Boolean)customFontSetting.get() && !Lang.vanillaFont()) {
            BetterChat betterChat = (BetterChat)Modules.get().get(BetterChat.class);
            return betterChat != null && betterChat.isActive();
        } else {
            return false;
        }
    }

    public static BetterChatConfigHolder.ChatAnimation getAnimation() {
        return animationSetting == null ? BetterChatConfigHolder.ChatAnimation.None : (BetterChatConfigHolder.ChatAnimation)animationSetting.get();
    }

    public static double getAnimationDuration() {
        return animationDurationSetting == null ? 0.25 : (Double)animationDurationSetting.get();
    }

    public static enum ChatAnimation {
        None,
        Fade,
        SlideUp,
        SlideLeft,
        Scale;

        private ChatAnimation() {
        }
    }
}
