package bep.hax.util;

import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.InventoryTweaks;
import net.minecraft.util.math.MathHelper;

public class InventoryTweaksConfigHolder {
    private static Setting<Boolean> hoverEffect;
    private static Setting<Double> hoverEffectScale;
    private static Setting<Boolean> fade;
    private static Setting<Double> fadeDuration;
    private static Setting<Boolean> layoutButtons;
    private static Setting<Boolean> layoutButtonsInInventory;
    private static Setting<Integer> layoutOffsetX;
    private static Setting<Integer> layoutOffsetY;
    private static Setting<Boolean> restockArmor;
    private static Setting<Boolean> restockAutoClose;
    private static Setting<InventoryLayout.RestockMode> restockMode;
    private static Setting<Integer> restockVerify;
    private static float fadeAlpha;
    private static long lastNanos;

    public InventoryTweaksConfigHolder() {
    }

    public static void setHoverEffectSetting(Setting<Boolean> setting) {
        hoverEffect = setting;
    }

    public static void setHoverEffectScaleSetting(Setting<Double> setting) {
        hoverEffectScale = setting;
    }

    public static void setFadeSetting(Setting<Boolean> setting) {
        fade = setting;
    }

    public static void setFadeDurationSetting(Setting<Double> setting) {
        fadeDuration = setting;
    }

    public static void setLayoutButtonsSetting(Setting<Boolean> setting) {
        layoutButtons = setting;
    }

    public static void setLayoutButtonsInInventorySetting(Setting<Boolean> setting) {
        layoutButtonsInInventory = setting;
    }

    public static void setLayoutOffsetXSetting(Setting<Integer> setting) {
        layoutOffsetX = setting;
    }

    public static void setLayoutOffsetYSetting(Setting<Integer> setting) {
        layoutOffsetY = setting;
    }

    public static void setRestockArmorSetting(Setting<Boolean> setting) {
        restockArmor = setting;
    }

    public static void setRestockAutoCloseSetting(Setting<Boolean> setting) {
        restockAutoClose = setting;
    }

    public static void setRestockModeSetting(Setting<InventoryLayout.RestockMode> setting) {
        restockMode = setting;
    }

    public static void setRestockVerifySetting(Setting<Integer> setting) {
        restockVerify = setting;
    }

    public static boolean moduleActive() {
        InventoryTweaks module = (InventoryTweaks)Modules.get().get(InventoryTweaks.class);
        return module != null && module.isActive();
    }

    public static boolean hoverEffectEnabled() {
        return moduleActive() && hoverEffect != null && (Boolean)hoverEffect.get();
    }

    public static float hoverEffectScale() {
        return hoverEffectScale != null ? ((Double)hoverEffectScale.get()).floatValue() : 1.4F;
    }

    public static boolean isFadeActive() {
        return moduleActive() && fade != null && (Boolean)fade.get();
    }

    public static void resetFade() {
        fadeAlpha = 0.0F;
        lastNanos = 0L;
    }

    public static void updateFade(boolean targetVisible) {
        long now = System.nanoTime();
        float dt = lastNanos == 0L ? 0.0F : (float)(now - lastNanos) / 1.0E9F;
        lastNanos = now;
        dt = MathHelper.clamp(dt, 0.0F, 0.1F);
        if (!isFadeActive()) {
            fadeAlpha = targetVisible ? 1.0F : 0.0F;
        } else {
            float target = targetVisible ? 1.0F : 0.0F;
            double duration = fadeDuration != null ? (Double)fadeDuration.get() : 0.15;
            float step = duration <= 0.0 ? 1.0F : (float)(dt / duration);
            if (fadeAlpha < target) {
                fadeAlpha = Math.min(target, fadeAlpha + step);
            } else if (fadeAlpha > target) {
                fadeAlpha = Math.max(target, fadeAlpha - step);
            }
        }
    }

    public static float getFadeAlpha() {
        return fadeAlpha;
    }

    public static boolean layoutButtonsEnabled() {
        return moduleActive() && layoutButtons != null && (Boolean)layoutButtons.get();
    }

    public static boolean layoutButtonsInInventory() {
        return layoutButtonsInInventory != null && (Boolean)layoutButtonsInInventory.get();
    }

    public static int layoutOffsetX() {
        return layoutOffsetX != null ? (Integer)layoutOffsetX.get() : 0;
    }

    public static int layoutOffsetY() {
        return layoutOffsetY != null ? (Integer)layoutOffsetY.get() : 0;
    }

    public static InventoryLayout.RestockMode restockMode() {
        return restockMode != null ? (InventoryLayout.RestockMode)restockMode.get() : InventoryLayout.RestockMode.CLICK;
    }

    public static int restockVerify() {
        return restockVerify != null ? (Integer)restockVerify.get() : 10;
    }

    public static boolean restockArmor() {
        return restockArmor == null || (Boolean)restockArmor.get();
    }

    public static boolean restockAutoClose() {
        return restockAutoClose != null && (Boolean)restockAutoClose.get();
    }
}
