package bep.hax.gui.theme.style;

public final class Geometry {
    public final double pad;
    public final double rowPad;
    public final double rowGap;
    public final double windowRadiusK;
    public final double smallRadiusCap;
    public final double toggleAspect;
    public final double knobInset;
    public final double sliderTrack;
    public final double scrollThumb;
    public final double barWidth;
    public final double dotSize;
    public final double shadowBlur;
    public final double shadowDrop;
    public final double tabMargin;
    public final double tabPad;
    public final double tabGap;
    public final double tabIndent;
    public final double brandMargin;
    public final Geometry.TabAnchor tabAnchor;
    public final Geometry.TabFill tabFill;
    public final boolean barBrand;
    public final boolean brandTrailing;

    private Geometry(Geometry.Builder b) {
        if (b.tabAnchor == null) {
            throw new IllegalStateException("geo.tabAnchor is not set");
        } else if (b.tabFill == null) {
            throw new IllegalStateException("geo.tabFill is not set");
        } else {
            this.pad = b.pad;
            this.rowPad = b.rowPad;
            this.rowGap = b.rowGap;
            this.windowRadiusK = b.windowRadiusK;
            this.smallRadiusCap = b.smallRadiusCap;
            this.toggleAspect = b.toggleAspect;
            this.knobInset = b.knobInset;
            this.sliderTrack = b.sliderTrack;
            this.scrollThumb = b.scrollThumb;
            this.barWidth = b.barWidth;
            this.dotSize = b.dotSize;
            this.shadowBlur = b.shadowBlur;
            this.shadowDrop = b.shadowDrop;
            this.tabMargin = b.tabMargin;
            this.tabPad = b.tabPad;
            this.tabGap = b.tabGap;
            this.tabIndent = b.tabIndent;
            this.brandMargin = b.brandMargin;
            this.tabAnchor = b.tabAnchor;
            this.tabFill = b.tabFill;
            this.barBrand = b.barBrand;
            this.brandTrailing = b.brandTrailing;
        }
    }

    public static final class Builder {
        public double pad;
        public double rowPad;
        public double rowGap;
        public double windowRadiusK;
        public double smallRadiusCap;
        public double toggleAspect = 1.9;
        public double knobInset = 2.0;
        public double sliderTrack;
        public double scrollThumb;
        public double barWidth = 2.0;
        public double dotSize = 6.0;
        public double shadowBlur;
        public double shadowDrop;
        public double tabMargin;
        public double tabPad;
        public double tabGap;
        public double tabIndent;
        public double brandMargin = 8.0;
        public Geometry.TabAnchor tabAnchor;
        public Geometry.TabFill tabFill;
        public boolean barBrand;
        public boolean brandTrailing;

        Builder() {
        }

        Builder(Geometry g) {
            this.pad = g.pad;
            this.rowPad = g.rowPad;
            this.rowGap = g.rowGap;
            this.windowRadiusK = g.windowRadiusK;
            this.smallRadiusCap = g.smallRadiusCap;
            this.toggleAspect = g.toggleAspect;
            this.knobInset = g.knobInset;
            this.sliderTrack = g.sliderTrack;
            this.scrollThumb = g.scrollThumb;
            this.barWidth = g.barWidth;
            this.dotSize = g.dotSize;
            this.shadowBlur = g.shadowBlur;
            this.shadowDrop = g.shadowDrop;
            this.tabMargin = g.tabMargin;
            this.tabPad = g.tabPad;
            this.tabGap = g.tabGap;
            this.tabIndent = g.tabIndent;
            this.brandMargin = g.brandMargin;
            this.tabAnchor = g.tabAnchor;
            this.tabFill = g.tabFill;
            this.barBrand = g.barBrand;
            this.brandTrailing = g.brandTrailing;
        }

        Geometry build() {
            return new Geometry(this);
        }
    }

    public static enum TabAnchor {
        Top,
        Bottom,
        Left;

        private TabAnchor() {
        }
    }

    public static enum TabFill {
        Hug,
        Stretch;

        private TabFill() {
        }
    }
}
