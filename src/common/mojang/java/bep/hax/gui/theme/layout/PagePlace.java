package bep.hax.gui.theme.layout;

public final class PagePlace {
    private PagePlace() {
    }

    public static void place(double screenW, double screenH, double insetL, double insetT, double insetR, double insetB, double w, double h, double[] out) {
        out[0] = axis(screenW, insetL, insetR, w);
        out[1] = axis(screenH, insetT, insetB, h);
    }

    private static double axis(double screen, double before, double after, double size) {
        double free = screen - before - after;
        return size > free ? Math.round(Math.max(0.0, Math.max(before, screen - size))) : Math.round(before + free / 2.0 - size / 2.0);
    }
}
