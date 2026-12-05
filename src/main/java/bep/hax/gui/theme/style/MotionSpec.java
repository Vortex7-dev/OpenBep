package bep.hax.gui.theme.style;

import bep.hax.gui.theme.anim.Ease;

public final class MotionSpec {
    public final double hoverTau;
    public final double hoverOutTau;
    public final double pressTau;
    public final double focusTau;
    public final boolean toggleSpring;
    public final double toggleSeconds;
    public final double toggleResponse;
    public final double toggleZeta;
    public final Ease.Curve toggleCurve;
    public final double activeSeconds;
    public final Ease.Curve activeCurve;
    public final double expandSeconds;
    public final Ease.Curve expandCurve;
    public final double fadeSeconds;
    public final double revealSeconds;
    public final Ease.Curve revealCurve;
    public final double riseUnits;
    public final double slideUnits;
    public final double travelSeconds;
    public final Ease.Curve travelCurve;
    public final MotionSpec.Stagger stagger;
    public final double staggerCap;
    public final double rowStep;
    public final int rowMax;
    public final double quickSeconds;
    public final double glideLead;
    public final double glideTrail;
    public final double glideZeta;
    public final double lineSeconds;
    public final Ease.Curve lineCurve;
    public final double washSeconds;

    private MotionSpec(MotionSpec.Builder b) {
        this.hoverTau = b.hoverTau;
        this.hoverOutTau = b.hoverOutTau;
        this.pressTau = b.pressTau;
        this.focusTau = b.focusTau;
        this.toggleSpring = b.toggleSpring;
        this.toggleSeconds = b.toggleSeconds;
        this.toggleResponse = b.toggleResponse;
        this.toggleZeta = b.toggleZeta;
        this.toggleCurve = need(b.toggleCurve, "toggleCurve");
        this.activeSeconds = b.activeSeconds;
        this.activeCurve = need(b.activeCurve, "activeCurve");
        this.expandSeconds = b.expandSeconds;
        this.expandCurve = need(b.expandCurve, "expandCurve");
        this.fadeSeconds = b.fadeSeconds;
        this.revealSeconds = b.revealSeconds;
        this.revealCurve = need(b.revealCurve, "revealCurve");
        this.riseUnits = b.riseUnits;
        this.slideUnits = b.slideUnits;
        this.travelSeconds = b.travelSeconds;
        this.travelCurve = need(b.travelCurve, "travelCurve");
        this.stagger = need(b.stagger, "stagger");
        this.staggerCap = b.staggerCap;
        this.rowStep = b.rowStep;
        this.rowMax = b.rowMax;
        this.quickSeconds = b.quickSeconds;
        this.glideLead = b.glideLead;
        this.glideTrail = b.glideTrail;
        this.glideZeta = b.glideZeta;
        this.lineSeconds = b.lineSeconds;
        this.lineCurve = need(b.lineCurve, "lineCurve");
        this.washSeconds = b.washSeconds;
    }

    private static <T> T need(T value, String name) {
        if (value == null) {
            throw new IllegalStateException("motion." + name + " is not set");
        } else {
            return value;
        }
    }

    public static final class Builder {
        public double hoverTau;
        public double hoverOutTau;
        public double pressTau;
        public double focusTau;
        public boolean toggleSpring;
        public double toggleSeconds;
        public double toggleResponse;
        public double toggleZeta = 1.0;
        public Ease.Curve toggleCurve;
        public double activeSeconds;
        public Ease.Curve activeCurve;
        public double expandSeconds;
        public Ease.Curve expandCurve;
        public double fadeSeconds;
        public double revealSeconds;
        public Ease.Curve revealCurve;
        public double riseUnits;
        public double slideUnits;
        public double travelSeconds;
        public Ease.Curve travelCurve;
        public MotionSpec.Stagger stagger;
        public double staggerCap;
        public double rowStep;
        public int rowMax;
        public double quickSeconds;
        public double glideLead;
        public double glideTrail;
        public double glideZeta = 1.0;
        public double lineSeconds;
        public Ease.Curve lineCurve;
        public double washSeconds;

        Builder() {
        }

        Builder(MotionSpec m) {
            this.hoverTau = m.hoverTau;
            this.hoverOutTau = m.hoverOutTau;
            this.pressTau = m.pressTau;
            this.focusTau = m.focusTau;
            this.toggleSpring = m.toggleSpring;
            this.toggleSeconds = m.toggleSeconds;
            this.toggleResponse = m.toggleResponse;
            this.toggleZeta = m.toggleZeta;
            this.toggleCurve = m.toggleCurve;
            this.activeSeconds = m.activeSeconds;
            this.activeCurve = m.activeCurve;
            this.expandSeconds = m.expandSeconds;
            this.expandCurve = m.expandCurve;
            this.fadeSeconds = m.fadeSeconds;
            this.revealSeconds = m.revealSeconds;
            this.revealCurve = m.revealCurve;
            this.riseUnits = m.riseUnits;
            this.slideUnits = m.slideUnits;
            this.travelSeconds = m.travelSeconds;
            this.travelCurve = m.travelCurve;
            this.stagger = m.stagger;
            this.staggerCap = m.staggerCap;
            this.rowStep = m.rowStep;
            this.rowMax = m.rowMax;
            this.quickSeconds = m.quickSeconds;
            this.glideLead = m.glideLead;
            this.glideTrail = m.glideTrail;
            this.glideZeta = m.glideZeta;
            this.lineSeconds = m.lineSeconds;
            this.lineCurve = m.lineCurve;
            this.washSeconds = m.washSeconds;
        }

        MotionSpec build() {
            return new MotionSpec(this);
        }
    }

    public static enum Stagger {
        None,
        X,
        Diagonal;

        private Stagger() {
        }
    }
}
