package bep.hax.gui.theme.anim;

import bep.hax.gui.theme.style.MotionSpec;

public final class Touch {
    public double hover;
    public double press;
    public double focus;

    public Touch() {
    }

    public void step(Motion m, MotionSpec s, boolean over, boolean down, boolean inFocus) {
        double dt = m.fadeDt();
        this.hover = Ease.approach(this.hover, over ? 1.0 : 0.0, dt, over ? s.hoverTau : s.hoverOutTau);
        this.press = Ease.approach(this.press, down ? 1.0 : 0.0, dt, s.pressTau);
        this.focus = Ease.approach(this.focus, inFocus ? 1.0 : 0.0, dt, s.focusTau);
    }
}
