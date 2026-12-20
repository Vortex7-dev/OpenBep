package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.style.BepStyle;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.WHorizontalSeparator;

public class WBepHorizontalSeparator extends WHorizontalSeparator implements BepWidget {
    public WBepHorizontalSeparator(String text) {
        super(text);
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepStyle st = theme.style;
        double line = theme.hairline();
        if (this.text == null) {
            BepPaint.separator(this.sink(renderer), st, theme.tones, this.x, this.y, this.width, this.height, this.x, this.x, line);
        } else {
            double gap = theme.scale(4.0);
            double tx = BepPaint.separatorLabelX(st, this.x, this.width, this.textWidth);
            BepPaint.separator(this.sink(renderer), st, theme.tones, this.x, this.y, this.width, this.height, tx - gap, tx + this.textWidth + gap, line);
            renderer.text(this.text, tx, this.y, theme.tones.sepText, false);
        }
    }
}
