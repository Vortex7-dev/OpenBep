package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.style.Tones;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.WLabel;

public class WBepLabel extends WLabel implements BepWidget {
    public WBepLabel(String text, boolean title) {
        super(text, title);
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        if (!this.text.isEmpty()) {
            Tones t = this.tones();
            renderer.text(this.text, this.x, this.y, this.color != null ? this.color : (this.title ? t.title : t.text), this.title);
        }
    }
}
