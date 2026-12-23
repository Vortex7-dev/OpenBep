package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepWidget;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.WQuad;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WBepQuad extends WQuad implements BepWidget {
    public WBepQuad(Color color) {
        super(color);
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepPaint.swatch(this.sink(renderer), theme.tones, this.x, this.y, this.width, this.height, theme.smallRadius(), theme.hairline(), this.color);
    }
}
