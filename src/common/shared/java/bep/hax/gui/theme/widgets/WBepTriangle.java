package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.style.Tones;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.pressable.WTriangle;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WBepTriangle extends WTriangle implements BepWidget {
    private final Touch touch = new Touch();
    private final Color ink = new Color();

    public WBepTriangle() {
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        Tones t = theme.tones;
        this.touch.step(theme.motion, theme.style.motion, this.hot(this.mouseOver), this.pressed, false);
        BepColor.mix(this.ink, t.textDim, t.text, this.touch.hover);
        BepColor.mix(this.ink, this.ink, t.accent, this.touch.press);
        renderer.rotatedQuad(this.x, this.y, this.width, this.height, this.rotation, GuiRenderer.TRIANGLE, this.ink);
    }
}
