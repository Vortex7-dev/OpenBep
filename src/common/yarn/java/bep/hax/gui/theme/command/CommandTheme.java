package bep.hax.gui.theme.command;

import bep.hax.gui.theme.BepGuiTheme;
import meteordevelopment.meteorclient.gui.tabs.TabScreen;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.IntSetting.Builder;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.StringSetting;

public class CommandTheme extends BepGuiTheme {
    public static final String NAME = "BepHax Command";
    public final Setting<Integer> resultRows = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("result-rows")).description("Rows shown before the result list scrolls.")).defaultValue(9))
                .min(5)
                .max(14)
                .sliderRange(5, 14)
                .build()
        );
    public final Setting<Boolean> closeOnEnter = this.sgGeneral
        .add(
            ((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder()
                            .name("close-on-enter"))
                        .description("Closes the menu after Enter toggles a module."))
                    .defaultValue(false))
                .build()
        );
    public final Setting<String> recentModules = this.sgGeneral
        .add(
            ((StringSetting.Builder)((StringSetting.Builder)((StringSetting.Builder)((StringSetting.Builder)new StringSetting.Builder()
                                .name("recent-modules"))
                            .description("Modules last toggled or opened from the menu."))
                        .defaultValue(""))
                    .visible(() -> false))
                .build()
        );

    public CommandTheme() {
        super("BepHax Command", CommandStyle.create());
    }

    @Override
    public TabScreen modulesScreen() {
        return new CommandModulesScreen(this);
    }
}
