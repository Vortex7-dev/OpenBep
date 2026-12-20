package bep.hax.gui.theme.style;

public final class Defaults {
    public final int cornerRadius;
    public final boolean windowShadow;
    public final boolean indicatorBar;
    public final boolean indicatorDot;
    public final boolean categoryIcons;
    public final boolean reducedMotion;
    public final int backdropDim;

    private Defaults(Defaults.Builder b) {
        if (!b.indicatorBar && !b.indicatorDot) {
            throw new IllegalStateException("defaults: indicatorBar or indicatorDot must be set");
        } else {
            this.cornerRadius = b.cornerRadius;
            this.windowShadow = b.windowShadow;
            this.indicatorBar = b.indicatorBar;
            this.indicatorDot = b.indicatorDot;
            this.categoryIcons = b.categoryIcons;
            this.reducedMotion = b.reducedMotion;
            this.backdropDim = b.backdropDim;
        }
    }

    public static final class Builder {
        public int cornerRadius;
        public boolean windowShadow;
        public boolean indicatorBar;
        public boolean indicatorDot;
        public boolean categoryIcons;
        public boolean reducedMotion;
        public int backdropDim;

        Builder() {
        }

        Builder(Defaults d) {
            this.cornerRadius = d.cornerRadius;
            this.windowShadow = d.windowShadow;
            this.indicatorBar = d.indicatorBar;
            this.indicatorDot = d.indicatorDot;
            this.categoryIcons = d.categoryIcons;
            this.reducedMotion = d.reducedMotion;
            this.backdropDim = d.backdropDim;
        }

        Defaults build() {
            return new Defaults(this);
        }
    }
}
