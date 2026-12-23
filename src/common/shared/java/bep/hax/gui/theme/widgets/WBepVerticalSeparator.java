package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.WVerticalSeparator;

public class WBepVerticalSeparator extends WVerticalSeparator implements BepWidget {
    public WBepVerticalSeparator() {
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        double line = theme.hairline();
        BepPaint.verticalSeparator(this.sink(renderer), theme.tones, this.x + BepRender.snap((this.width - line) / 2.0), this.y, line, this.height);
    }
}
