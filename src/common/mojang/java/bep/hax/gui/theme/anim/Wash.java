package bep.hax.gui.theme.anim;

public final class Wash {
    private Wash() {
    }

    public static void span(double x, double w, double origin, double progress, double[] out) {
        if (!(w > 0.0)) {
            out[0] = x;
            out[1] = 0.0;
        } else {
            double p = progress > 0.0 ? Math.min(progress, 1.0) : 0.0;
            double from = origin >= x ? Math.min(origin, x + w) : x;
            out[0] = x + (from - x) * (1.0 - p);
            out[1] = w * p;
        }
    }
}
