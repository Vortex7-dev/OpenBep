package bep.hax.gui.theme;

import bep.hax.gui.theme.layout.KeyMask;
import bep.hax.util.BepCompat;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.BiConsumer;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.WidgetScreen;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.renderer.text.VanillaTextRenderer;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.client.gui.screen.Screen;

public final class BepPlatform {
    public static final int LEFT = 0;
    public static final int RIGHT = 1;
    public static final int KEY_FIND = 70;
    public static final int KEY_COPY = 67;
    public static final int KEY_PASTE = 86;
    public static final int KEY_UP = 265;
    public static final int KEY_DOWN = 264;
    public static final int KEY_TAB = 258;
    public static final int KEY_ENTER = 257;
    public static final int KEY_KP_ENTER = 335;
    public static final boolean MAC = BepCompat.isMac();
    private static final int SHORTCUT_MASK = MAC ? 8 : 2;
    private static final int LOCK_MASK = 48;
    private static final MethodHandle FILL = findFill();

    private BepPlatform() {
    }

    public static Screen screen() {
        return MeteorClient.mc.currentScreen;
    }

    public static void open(Screen screen) {
        MeteorClient.mc.setScreen(screen);
    }

    public static String clipboard() {
        return MeteorClient.mc.keyboard.getClipboard();
    }

    public static void hideHud(boolean hidden) {
        MeteorClient.mc.options.hudHidden = hidden;
    }

    public static boolean windowActive() {
        return MeteorClient.mc.isWindowFocused();
    }

    public static double screenAlpha() {
        return MeteorClient.mc.currentScreen instanceof WidgetScreen widgetScreen ? widgetScreen.animProgress : 1.0;
    }

    public static boolean ctrlOnly(int mods) {
        return KeyMask.only(mods, SHORTCUT_MASK, 48);
    }

    public static ItemStack icon(Category category) {
        return category.icon;
    }

    public static ItemStack stack(Item item) {
        return item.getDefaultStack();
    }

    public static void searchTitles(String text, BiConsumer<Module, String> out) {
        BepCompat.searchTitles(text, out);
    }

    public static boolean vanillaFont(GuiTheme theme) {
        return theme.textRenderer() == VanillaTextRenderer.INSTANCE;
    }

    public static boolean textDeferred() {
        return false;
    }

    public static boolean deferredFill(GuiRenderer renderer, WWidget widget, Color color) {
        if (FILL == null) {
            return false;
        } else {
            try {
                FILL.invokeExact((GuiRenderer)renderer, (WWidget)widget, (Color)color);
                return true;
            } catch (Error | RuntimeException failure) {
                throw failure;
            } catch (Throwable unexpected) {
                throw new IllegalStateException(unexpected);
            }
        }
    }

    private static MethodHandle findFill() {
        try {
            return MethodHandles.lookup().findVirtual(GuiRenderer.class, "fill", MethodType.methodType(void.class, WWidget.class, Color.class));
        } catch (NoSuchMethodException ignored) {
            return null;
        } catch (IllegalAccessException accessError) {
            throw new IllegalStateException(accessError);
        }
    }
}
