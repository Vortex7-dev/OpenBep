package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.style.BepStyle;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.input.WSlider;

public class WBepSlider extends WSlider implements BepWidget {
    private final Touch touch = new Touch();

    public WBepSlider(double value, double min, double max) {
        super(value, min, max);
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepStyle st = theme.style;
        BepRender.QuadSink s = this.sink(renderer);
        this.touch.step(theme.motion, st.motion, this.hot(this.handleMouseOver), this.dragging, false);
        double handle = this.handleSize();
        double valueWidth = this.valueWidth();
        double th = BepRender.hairline(theme.scale(st.geo.sliderTrack));
        double inset = BepRender.snap(handle / 2.0);
        double ty = this.y + BepRender.snap((this.height - th) / 2.0);
        BepPaint.sliderTrack(s, st, theme.tones, this.x + inset, ty, this.width - inset * 2.0, th, valueWidth + handle / 2.0 - inset + th / 2.0);
        BepPaint.sliderHandle(s, st, theme.tones, this.x + valueWidth, this.y + this.height / 2.0 - handle / 2.0, handle, this.touch);
    }
}
