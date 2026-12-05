package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Knob;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.style.BepStyle;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.pressable.WCheckbox;

public class WBepCheckbox extends WCheckbox implements BepWidget {
    private final Touch touch = new Touch();
    private final Knob knob;

    public WBepCheckbox(boolean checked) {
        super(checked);
        this.knob = new Knob(checked);
    }

    protected void onCalculateSize() {
        double pad = this.pad();
        double s = this.theme.textHeight();
        this.width = pad + Math.round(s * BepPaint.toggleAspect(this.style())) + pad;
        this.height = pad + s + pad;
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepStyle st = theme.style;
        this.touch.step(theme.motion, st.motion, this.hot(this.mouseOver), this.pressed, false);
        this.knob.step(theme.motion, st.motion, this.checked);
        double pad = BepRender.snap(this.pad());
        double th = BepRender.snap(theme.textHeight());
        double ty = this.y + BepRender.snap((this.height - th) / 2.0);
        BepPaint.toggle(
            this.sink(renderer), st, theme.tones, this.x + pad, ty, this.width - pad * 2.0, th, this.knob.on, this.knob.place, this.touch, theme.hairline()
        );
    }
}
