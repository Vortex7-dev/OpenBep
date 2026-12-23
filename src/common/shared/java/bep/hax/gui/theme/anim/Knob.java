package bep.hax.gui.theme.anim;

import bep.hax.gui.theme.style.MotionSpec;

public final class Knob {
    private final Spring spring = new Spring(0.002);
    private double progress;
    public double place;
    public double on;

    public Knob(boolean checked) {
        this.progress = checked ? 1.0 : 0.0;
        this.spring.set(this.progress);
        this.place = this.on = this.progress;
    }

    public void step(Motion m, MotionSpec s, boolean checked) {
        double target = checked ? 1.0 : 0.0;
        if (s.toggleSpring) {
            this.place = this.spring.step(target, m.moveDt(), s.toggleResponse, s.toggleZeta);
            this.on = Math.min(Math.max(this.place, 0.0), 1.0);
        } else {
            this.progress = Ease.ramp(this.progress, target, m.moveDt(), s.toggleSeconds);
            this.place = this.on = Ease.apply(s.toggleCurve, this.progress);
        }
    }
}
