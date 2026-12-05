package bep.hax.gui.theme.cards;

import bep.hax.gui.theme.BepGuiTheme;
import meteordevelopment.meteorclient.gui.tabs.TabScreen;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;

public class CardsTheme extends BepGuiTheme {
    public static final String NAME = "BepHax Cards";
    public final Setting<CardsTheme.CardSize> cardSize = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("card-size")).description("Size of module cards.")).defaultValue(CardsTheme.CardSize.Comfortable))
                .build()
        );
    public final Setting<String> lastCategory = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                                .name("last-category"))
                            .description("Last opened category."))
                        .defaultValue("all"))
                    .visible(() -> false))
                .build()
        );

    public CardsTheme() {
        super("BepHax Cards", CardsStyle.create());
    }

    @Override
    public TabScreen modulesScreen() {
        return new CardsModulesScreen(this);
    }

    public static enum CardSize {
        Comfortable,
        Dense;

        private CardSize() {
        }
    }
}
