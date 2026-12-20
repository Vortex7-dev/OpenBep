package bep.hax.gui.theme.rail;

import bep.hax.gui.theme.BepGuiTheme;
import meteordevelopment.meteorclient.gui.tabs.TabScreen;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.settings.StringSetting;

public class RailTheme extends BepGuiTheme {
    public static final String NAME = "BepHax Rail";
    public final Setting<Boolean> moduleDescriptions = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("module-descriptions")).description("Shows a line of description under each module."))
                    .defaultValue(true))
                .build()
        );
    public final Setting<String> lastCategory = this.sgGeneral
        .add(
            ((StringSetting.Builder)((StringSetting.Builder)((StringSetting.Builder)((StringSetting.Builder)new StringSetting.Builder()
                                .name("last-category"))
                            .description("Last opened category."))
                        .defaultValue(""))
                    .visible(() -> false))
                .build()
        );

    public RailTheme() {
        super("BepHax Rail", RailStyle.create());
    }

    @Override
    public TabScreen modulesScreen() {
        return new RailModulesScreen(this);
    }
}
