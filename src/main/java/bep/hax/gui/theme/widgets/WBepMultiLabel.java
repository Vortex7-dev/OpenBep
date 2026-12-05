package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.style.Tones;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.WMultiLabel;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WBepMultiLabel extends WMultiLabel implements BepWidget {
    public WBepMultiLabel(String text, boolean title, double maxWidth) {
        super(text, title, maxWidth);
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        Tones t = this.tones();
        double h = this.theme.textHeight(this.title);
        Color ink = this.color != null ? this.color : (this.title ? t.title : t.text);

        for (int i = 0; i < this.lines.size(); i++) {
            renderer.text((String)this.lines.get(i), this.x, this.y + h * i, ink, this.title);
        }
    }
}
