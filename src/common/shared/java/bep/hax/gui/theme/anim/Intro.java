package bep.hax.gui.theme.anim;

import bep.hax.gui.theme.style.MotionSpec;

public final class Intro {
    public static final int NONE = 0;
    public static final int QUICK = 1;
    public static final int FULL = 2;
    public int kind = -1;
    public double start;

    public Intro() {
    }

    public void arm(Motion m, MotionSpec s, double stampTime, long stampFrame, boolean full, boolean quick, double u, int row) {
        if (this.kind < 0) {
            long age = m.frameId() - stampFrame;
            boolean animated = m.fadeDt() != Double.POSITIVE_INFINITY;
            if (animated && full && age >= 0L && age <= 1L) {
                this.kind = 2;
                this.start = stampTime + Ease.stagger(u, s.staggerCap) + Math.min(Math.max(row, 0), s.rowMax) * s.rowStep;
            } else if (animated && quick && s.quickSeconds > 0.0) {
                this.kind = 1;
                this.start = m.now();
            } else {
                this.kind = 0;
                this.start = m.now();
            }
        }
    }

    public double alpha(Motion m, MotionSpec s) {
        if (this.kind == 2) {
            return Ease.apply(Ease.Curve.CubicOut, m.fade(this.start, 0.0, s.fadeSeconds));
        } else {
            return this.kind == 1 ? Ease.apply(Ease.Curve.CubicOut, m.fade(this.start, 0.0, s.quickSeconds)) : 1.0;
        }
    }

    public double travel(Motion m, MotionSpec s) {
        return this.kind != 2 ? 0.0 : 1.0 - Ease.apply(s.travelCurve, m.travel(this.start, 0.0, s.travelSeconds));
    }

    public boolean started(Motion m) {
        return this.kind != 2 || m.now() >= this.start || m.moveDt() == Double.POSITIVE_INFINITY;
    }

    public boolean done(Motion m, MotionSpec s) {
        if (this.kind != 2) {
            return this.kind == 1 ? m.fade(this.start, 0.0, s.quickSeconds) >= 1.0 : true;
        } else {
            return m.fade(this.start, 0.0, s.fadeSeconds) >= 1.0 && m.travel(this.start, 0.0, s.travelSeconds) >= 1.0;
        }
    }
}
