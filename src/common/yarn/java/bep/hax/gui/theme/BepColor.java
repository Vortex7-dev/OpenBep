package bep.hax.gui.theme;

import bep.hax.gui.theme.style.Rgba;
import meteordevelopment.meteorclient.utils.render.color.Color;

public final class BepColor {
    private static final double[] LINEAR = new double[256];
    private static final int DARK_INK = 15;
    private static final double DARK_INK_LUMINANCE;

    private BepColor() {
    }

    public static Color set(Color out, Rgba c) {
        return out.set(c.r(), c.g(), c.b(), c.a());
    }

    public static Color mix(Color out, Color a, Color b, double t) {
        t = unit(t);
        return out.set(blend(a.r, b.r, t), blend(a.g, b.g, t), blend(a.b, b.b, t), blend(a.a, b.a, t));
    }

    public static Color mixRgb(Color out, Color a, Color b, double t) {
        t = unit(t);
        return out.set(blend(a.r, b.r, t), blend(a.g, b.g, t), blend(a.b, b.b, t), a.a);
    }

    public static Color fade(Color out, Color c, double mul) {
        return out.set(c.r, c.g, c.b, (int)Math.round(c.a * unit(mul)));
    }

    public static Color lift(Color out, Color c, int add) {
        return out.set(c.r + add, c.g + add, c.b + add, c.a);
    }

    public static double luminance(Color c) {
        return 0.2126 * LINEAR[clamp(c.r)] + 0.7152 * LINEAR[clamp(c.g)] + 0.0722 * LINEAR[clamp(c.b)];
    }

    public static double contrast(Color a, Color b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    public static Color inkOn(Color out, Color fill) {
        double l = luminance(fill);
        boolean dark = (l + 0.05) / (DARK_INK_LUMINANCE + 0.05) >= 1.05 / (l + 0.05);
        int v = dark ? 15 : 255;
        return out.set(v, v, v, 255);
    }

    private static int blend(int a, int b, double t) {
        return (int)Math.round(a + (b - a) * t);
    }

    private static double unit(double v) {
        return v > 0.0 ? Math.min(v, 1.0) : 0.0;
    }

    private static int clamp(int v) {
        return v < 0 ? 0 : Math.min(v, 255);
    }

    static {
        for (int i = 0; i < 256; i++) {
            double c = i / 255.0;
            LINEAR[i] = c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
        }

        DARK_INK_LUMINANCE = LINEAR[15];
    }
}
