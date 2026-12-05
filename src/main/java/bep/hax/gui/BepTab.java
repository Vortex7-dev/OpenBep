package bep.hax.gui;

import bep.hax.config.BepSystem;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.tabs.Tab;
import meteordevelopment.meteorclient.gui.tabs.TabScreen;
import meteordevelopment.meteorclient.gui.tabs.WindowTabScreen;
import meteordevelopment.meteorclient.settings.Settings;
import meteordevelopment.meteorclient.utils.misc.NbtUtils;
import net.minecraft.client.gui.screens.Screen;

public class BepTab extends Tab {
    public BepTab() {
        super("BepHax");
    }

    public TabScreen createScreen(GuiTheme theme) {
        return new BepTab.BepScreen(theme, this);
    }

    public boolean isScreen(Screen screen) {
        return screen instanceof BepTab.BepScreen;
    }

    public static class BepScreen extends WindowTabScreen {
        private final Settings settings;

        public BepScreen(GuiTheme theme, Tab tab) {
            super(theme, tab);
            this.settings = BepSystem.get().settings;
            this.settings.onActivated();
        }

        public void initWidgets() {
            this.add(this.theme.settings(this.settings)).expandX();
        }

        public void tick() {
            super.tick();
            this.settings.tick(this.window, this.theme);
        }

        public boolean toClipboard() {
            return NbtUtils.toClipboard(BepSystem.get());
        }

        public boolean fromClipboard() {
            return NbtUtils.fromClipboard(BepSystem.get());
        }
    }
}
