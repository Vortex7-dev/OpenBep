package bep.hax.gui.theme.compact;

import bep.hax.gui.theme.BepGuiTheme;
import meteordevelopment.meteorclient.gui.tabs.TabScreen;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;

public class CompactTheme extends BepGuiTheme {
    public static final String NAME = "BepHax Compact";
    public final Setting<CompactTheme.DockSide> dockSide = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("dock-side")).description("Screen edge the module column is docked to."))
                    .defaultValue(CompactTheme.DockSide.Left))
                .build()
        );
    public final Setting<Integer> columnWidth = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("column-width"))
                        .description("Width of the module column."))
                    .defaultValue(230))
                .min(180)
                .max(360)
                .sliderRange(180, 360)
                .build()
        );
    public final Setting<Boolean> singleOpen = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("single-open"))
                        .description("Opening a category closes the others."))
                    .defaultValue(false))
                .build()
        );
    public final Setting<String> openCategories = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                                .name("open-categories"))
                            .description("Categories open in the module column."))
                        .defaultValue(""))
                    .visible(() -> false))
                .build()
        );

    public CompactTheme() {
        super("BepHax Compact", CompactStyle.create());
    }

    @Override
    public TabScreen modulesScreen() {
        return new CompactModulesScreen(this);
    }

    public static enum DockSide {
        Left,
        Right;

        private DockSide() {
        }
    }
}
