package bep.hax.gui.theme;

import meteordevelopment.meteorclient.gui.DefaultSettingsWidgetFactory;

public class BepSettingsFactory extends DefaultSettingsWidgetFactory {
    private final double pad;

    public BepSettingsFactory(BepStyledTheme theme) {
        super(theme);
        this.pad = theme.style.geo.pad;
    }

    protected double settingTitleTopMargin() {
        return this.pad;
    }
}
