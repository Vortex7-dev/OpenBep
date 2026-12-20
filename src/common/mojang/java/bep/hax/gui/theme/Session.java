package bep.hax.gui.theme;

import bep.hax.gui.theme.anim.Glide;
import bep.hax.gui.theme.anim.Motion;

public final class Session {
    public double baseAlpha = 1.0;
    public double pageTime;
    public long pageFrame = Long.MIN_VALUE;
    public boolean pageFull;
    public double listTime;
    public long listFrame = Long.MIN_VALUE;
    public double barThickness;
    public double insetLeft;
    public double insetTop;
    public double insetRight;
    public double insetBottom;
    public long backdropFrame = -1L;
    public final Glide tabGlide = new Glide();
    public int tabCount = -1;
    private final double[] layers = new double[8];
    private int layerDepth;

    public Session() {
    }

    public void enterPage(Motion m, boolean fromGame) {
        this.pageTime = m.now();
        this.pageFrame = m.frameId();
        this.pageFull = fromGame;
    }

    public void enterList(Motion m) {
        this.listTime = m.now();
        this.listFrame = m.frameId();
    }

    public double layerAlpha() {
        return this.layerDepth == 0 ? 1.0 : this.layers[this.layerDepth - 1];
    }

    public void pushLayer(double alpha) {
        if (this.layerDepth == this.layers.length) {
            throw new IllegalStateException("layers nested deeper than " + this.layers.length);
        } else {
            this.layers[this.layerDepth] = this.layerAlpha() * alpha;
            this.layerDepth++;
        }
    }

    public void popLayer() {
        if (this.layerDepth == 0) {
            throw new IllegalStateException("no layer is open");
        } else {
            this.layerDepth--;
        }
    }
}
