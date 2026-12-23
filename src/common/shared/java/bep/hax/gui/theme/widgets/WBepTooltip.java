package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepPlatform;
import bep.hax.gui.theme.BepWidget;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.WTooltip;
import meteordevelopment.meteorclient.utils.Utils;

public class WBepTooltip extends WTooltip implements BepWidget {
    private static final double MAX_WIDTH = 420.0;
    private static final double MAX_SHARE = 0.4;

    public WBepTooltip(String text) {
        super(text);
    }

    public void init() {
        this.add(this.theme.label(this.text, Math.min(420.0, 0.4 * Utils.getWindowWidth() / this.theme.scale(1.0)))).pad(4.0);
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        if (!BepPlatform.textDeferred() || !BepPlatform.vanillaFont(theme) || !BepPlatform.deferredFill(renderer, this, theme.tones.popup)) {
            BepPaint.popup(this.sink(renderer), theme.tones, this.x, this.y, this.width, this.height, theme.radius(), theme.hairline(), 15);
        }
    }
}
