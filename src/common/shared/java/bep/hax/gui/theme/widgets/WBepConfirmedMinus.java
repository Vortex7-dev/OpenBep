package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.style.MotionSpec;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.pressable.WConfirmedMinus;

public class WBepConfirmedMinus extends WConfirmedMinus implements BepWidget {
    private final Touch touch = new Touch();
    private double armed;

    public WBepConfirmedMinus() {
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        MotionSpec spec = theme.style.motion;
        BepRender.QuadSink s = this.sink(renderer);
        double inset = this.pad() + theme.scale(1.0);
        this.touch.step(theme.motion, spec, this.hot(this.mouseOver), this.pressed, false);
        this.armed = Ease.approach(this.armed, this.pressedOnce ? 1.0 : 0.0, theme.motion.fadeDt(), spec.pressTau);
        BepPaint.ghost(s, theme.tones, this.x, this.y, this.width, this.height, theme.radius(), this.touch);
        BepPaint.alarm(s, theme.tones, this.x, this.y, this.width, this.height, theme.radius(), theme.hairline(), this.armed, false);
        BepPaint.sign(
            s, theme.tones, this.x + inset, this.y + inset, this.width - inset * 2.0, this.height - inset * 2.0, theme.scale(1.0), false, theme.tones.minus
        );
    }
}
