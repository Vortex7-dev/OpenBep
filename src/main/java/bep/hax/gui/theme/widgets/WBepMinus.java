package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Touch;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.pressable.WMinus;

public class WBepMinus extends WMinus implements BepWidget {
    private final Touch touch = new Touch();

    public WBepMinus() {
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepRender.QuadSink s = this.sink(renderer);
        double inset = this.pad() + theme.scale(1.0);
        this.touch.step(theme.motion, theme.style.motion, this.hot(this.mouseOver), this.pressed, false);
        BepPaint.ghost(s, theme.tones, this.x, this.y, this.width, this.height, theme.radius(), this.touch);
        BepPaint.sign(
            s, theme.tones, this.x + inset, this.y + inset, this.width - inset * 2.0, this.height - inset * 2.0, theme.scale(1.0), false, theme.tones.minus
        );
    }
}
