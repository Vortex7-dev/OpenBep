package bep.hax.gui.theme;

import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.util.math.MathHelper;

public final class BepRender {
    public static final int TOP_LEFT = 1;
    public static final int TOP_RIGHT = 2;
    public static final int BOTTOM_LEFT = 4;
    public static final int BOTTOM_RIGHT = 8;
    public static final int TOP = 3;
    public static final int BOTTOM = 12;
    public static final int ALL = 15;
    public static final int LEFT = 5;
    public static final int RIGHT = 10;
    private static final Color PX = new Color();
    private static final Color COVER = new Color(255, 255, 255, 255);
    private static final Color V0 = new Color();
    private static final Color V1 = new Color();
    private static final Color V2 = new Color();
    private static final Color V3 = new Color();
    private static final BepRender.RendererSink RENDERER = new BepRender.RendererSink();
    private static final BepRender.Paint PAINT = new BepRender.Paint();
    private static final double[] GRID_X = new double[5];
    private static final double[] GRID_Y = new double[5];
    private static final int[] GRID_ALPHA = new int[25];

    private BepRender() {
    }

    public static BepRender.QuadSink sink(GuiRenderer renderer) {
        RENDERER.renderer = renderer;
        return RENDERER;
    }

    public static void fill(BepRender.QuadSink r, double x, double y, double w, double h, double radius, int corners, Color color) {
        if (!(w <= 0.0) && !(h <= 0.0) && color.a > 0) {
            int rad = radius(radius, w, h);
            if (rad != 0 && corners != 0) {
                double cw = w - 2 * rad;
                double mh = h - 2 * rad;
                if (mh > 0.0) {
                    r.quad(x, y + rad, w, mh, color);
                }

                if (cw > 0.0) {
                    r.quad(x + rad, y, cw, rad, color);
                    r.quad(x + rad, y + h - rad, cw, rad, color);
                }

                corner(r, x, y, rad, 0.0, false, false, (corners & 1) != 0, color);
                corner(r, x + w - rad, y, rad, 0.0, true, false, (corners & 2) != 0, color);
                corner(r, x, y + h - rad, rad, 0.0, false, true, (corners & 4) != 0, color);
                corner(r, x + w - rad, y + h - rad, rad, 0.0, true, true, (corners & 8) != 0, color);
            } else {
                r.quad(x, y, w, h, color);
            }
        }
    }

    public static void fillGradient(
        BepRender.QuadSink r,
        double x,
        double y,
        double w,
        double h,
        double radius,
        int corners,
        Color topLeft,
        Color topRight,
        Color bottomRight,
        Color bottomLeft
    ) {
        if (!(w <= 0.0) && !(h <= 0.0) && (topLeft.a > 0 || topRight.a > 0 || bottomRight.a > 0 || bottomLeft.a > 0)) {
            if (same(topLeft, topRight) && same(topLeft, bottomRight) && same(topLeft, bottomLeft)) {
                fill(r, x, y, w, h, radius, corners, topLeft);
            } else {
                fill(PAINT.field(r, x, y, w, h, topLeft, topRight, bottomRight, bottomLeft).rows(y, y + h), x, y, w, h, radius, corners, COVER);
            }
        }
    }

    public static void outline(BepRender.QuadSink r, double x, double y, double w, double h, double radius, double thickness, int corners, Color color) {
        if (!(w <= 0.0) && !(h <= 0.0) && color.a > 0 && !(thickness <= 0.0)) {
            int rad = radius(radius, w, h);
            double t = thickness(thickness, w, h, rad, corners);
            if (rad != 0 && corners != 0) {
                double cw = w - 2 * rad;
                double mh = h - 2 * rad;
                if (cw > 0.0) {
                    r.quad(x + rad, y, cw, t, color);
                    r.quad(x + rad, y + h - t, cw, t, color);
                }

                if (mh > 0.0) {
                    r.quad(x, y + rad, t, mh, color);
                    r.quad(x + w - t, y + rad, t, mh, color);
                }

                corner(r, x, y, rad, t, false, false, (corners & 1) != 0, color);
                corner(r, x + w - rad, y, rad, t, true, false, (corners & 2) != 0, color);
                corner(r, x, y + h - rad, rad, t, false, true, (corners & 4) != 0, color);
                corner(r, x + w - rad, y + h - rad, rad, t, true, true, (corners & 8) != 0, color);
            } else {
                box(r, x, y, w, h, t, color);
            }
        }
    }

    public static void panel(BepRender.QuadSink r, double x, double y, double w, double h, double radius, double line, int corners, Color fill, Color border) {
        if (!(w <= 0.0) && !(h <= 0.0)) {
            if (border.a > 0 && !(line <= 0.0)) {
                if (fill.a > 0) {
                    inner(r, x, y, w, h, radius, line, corners, fill);
                }

                outline(r, x, y, w, h, radius, line, corners, border);
            } else {
                fill(r, x, y, w, h, radius, corners, fill);
            }
        }
    }

    public static void panelBand(
        BepRender.QuadSink r,
        double x,
        double y,
        double w,
        double h,
        double radius,
        double line,
        int corners,
        double from,
        double to,
        Color topLeft,
        Color topRight,
        Color bottomRight,
        Color bottomLeft,
        Color border
    ) {
        if (!(w <= 0.0) && !(h <= 0.0)) {
            from = Math.max(from, y);
            to = Math.min(to, y + h);
            if (!(to <= from)) {
                PAINT.field(r, x, from, w, to - from, topLeft, topRight, bottomRight, bottomLeft).rows(from, to);
                if (border.a > 0 && !(line <= 0.0)) {
                    inner(PAINT, x, y, w, h, radius, line, corners, COVER);
                    outline(PAINT.plain(), x, y, w, h, radius, line, corners, border);
                } else {
                    fill(PAINT, x, y, w, h, radius, corners, COVER);
                }
            }
        }
    }

    public static void shadow(BepRender.QuadSink r, double x, double y, double w, double h, double radius, double blur, double drop, Color color) {
        if (!(w <= 0.0) && !(h <= 0.0) && !(blur <= 0.0) && color.a > 0) {
            int rad = radius(radius, w, h);
            double side = blur;
            double upward = Math.max(0.0, blur - drop);
            double downward = Math.max(0.0, blur + drop);
            shadowCorner(r, x + rad, y + rad, rad, blur, upward, false, false, color);
            shadowCorner(r, x + w - rad, y + rad, rad, blur, upward, true, false, color);
            shadowCorner(r, x + rad, y + h - rad, rad, blur, downward, false, true, color);
            shadowCorner(r, x + w - rad, y + h - rad, rad, blur, downward, true, true, color);
            double cw = w - 2 * rad;
            double mh = h - 2 * rad;

            for (int k = 0; k < 3; k++) {
                Color near = V0.set(color.r, color.g, color.b, shade(color, k / 3.0));
                Color far = V1.set(color.r, color.g, color.b, shade(color, (k + 1) / 3.0));
                if (cw > 0.0) {
                    if (upward > 0.0) {
                        r.quad(x + rad, y - upward * (k + 1) / 3.0, cw, upward / 3.0, far, far, near, near);
                    }

                    if (downward > 0.0) {
                        r.quad(x + rad, y + h + downward * k / 3.0, cw, downward / 3.0, near, near, far, far);
                    }
                }

                if (mh > 0.0) {
                    r.quad(x - side * (k + 1) / 3.0, y + rad, side / 3.0, mh, far, near, near, far);
                    r.quad(x + w + side * k / 3.0, y + rad, side / 3.0, mh, near, far, far, near);
                }
            }
        }
    }

    public static void lightLine(BepRender.QuadSink r, double x, double y, double w, double thickness, double reach, Color from, Color to) {
        if (!(w <= 0.0) && !(thickness <= 0.0) && !(reach <= 0.0) && (from.a > 0 || to.a > 0)) {
            double span = w * Math.min(reach, 1.0);
            double start = x + (w - span) / 2.0;
            double feather = span * 0.2;
            Color fromClear = V0.set(from.r, from.g, from.b, 0);
            Color toClear = V1.set(to.r, to.g, to.b, 0);
            r.quad(start, y, feather, thickness, fromClear, from, from, fromClear);
            r.quad(start + feather, y, span - 2.0 * feather, thickness, from, to, to, from);
            r.quad(start + span - feather, y, feather, thickness, to, toClear, toClear, to);
        }
    }

    public static void pill(BepRender.QuadSink r, double x, double y, double w, double h, Color color, boolean flat, boolean faded) {
        if (!(w <= 0.0) && !(h <= 0.0) && color.a > 0) {
            if (flat) {
                r.quad(x, y, w, h, color);
            } else if (color.a < 255 || faded) {
                fill(r, x, y, w, h, h / 2.0, 15, color);
            } else if (w <= h) {
                r.disc(x, y + (h - w) / 2.0, w, color);
            } else {
                r.quad(x + h / 2.0, y, w - h, h, color);
                r.disc(x, y, h, color);
                r.disc(x + w - h, y, h, color);
            }
        }
    }

    public static double snap(double v) {
        return Math.rint(v);
    }

    public static double hairline(double scaled) {
        return Math.max(1.0, Math.rint(scaled));
    }

    private static boolean same(Color a, Color b) {
        return a.r == b.r && a.g == b.g && a.b == b.b && a.a == b.a;
    }

    private static int radius(double radius, double w, double h) {
        return (int)Math.max(0.0, Math.min((double)Math.round(radius), Math.floor(Math.min(w, h) / 2.0)));
    }

    private static double thickness(double thickness, double w, double h, int rad, int corners) {
        double t = Math.min(hairline(thickness), Math.min(w, h) / 2.0);
        return rad != 0 && corners != 0 ? Math.min(t, (double)rad) : t;
    }

    private static void box(BepRender.QuadSink r, double x, double y, double w, double h, double t, Color color) {
        r.quad(x, y, w, t, color);
        r.quad(x, y + h - t, w, t, color);
        if (!(h - 2.0 * t <= 0.0)) {
            r.quad(x, y + t, t, h - 2.0 * t, color);
            r.quad(x + w - t, y + t, t, h - 2.0 * t, color);
        }
    }

    private static void inner(BepRender.QuadSink r, double x, double y, double w, double h, double radius, double line, int corners, Color color) {
        int rad = radius(radius, w, h);
        double t = thickness(line, w, h, rad, corners);
        double iw = w - 2.0 * t;
        double ih = h - 2.0 * t;
        if (!(iw <= 0.0) && !(ih <= 0.0)) {
            if (rad != 0 && corners != 0) {
                double cw = w - 2 * rad;
                double mh = h - 2 * rad;
                double ri = rad - t;
                if (mh > 0.0) {
                    r.quad(x + t, y + rad, iw, mh, color);
                }

                if (!(ri <= 0.0)) {
                    if (cw > 0.0) {
                        r.quad(x + rad, y + t, cw, ri, color);
                        r.quad(x + rad, y + h - rad, cw, ri, color);
                    }

                    innerCorner(r, x, y, rad, t, false, false, (corners & 1) != 0, color);
                    innerCorner(r, x + w - rad, y, rad, t, true, false, (corners & 2) != 0, color);
                    innerCorner(r, x, y + h - rad, rad, t, false, true, (corners & 4) != 0, color);
                    innerCorner(r, x + w - rad, y + h - rad, rad, t, true, true, (corners & 8) != 0, color);
                }
            } else {
                r.quad(x + t, y + t, iw, ih, color);
            }
        }
    }

    private static void corner(BepRender.QuadSink r, double cx, double cy, int rad, double t, boolean right, boolean bottom, boolean round, Color color) {
        if (!round) {
            if (t <= 0.0) {
                r.quad(cx, cy, rad, rad, color);
            } else {
                px(r, cx, cy, rad, right, bottom, 0.0, 0.0, rad, t, color, 1.0);
                px(r, cx, cy, rad, right, bottom, 0.0, t, t, rad - t, color, 1.0);
            }
        } else {
            double ri = t <= 0.0 ? 0.0 : Math.max(0.0, rad - t);
            double rr = (double)rad * rad;
            double rri = ri * ri;
            int split = split(rad);

            for (int j = split; j < rad; j++) {
                double d = rad - (j + 0.5);
                double a = rad - Math.sqrt(rr - d * d);
                double b = d < ri ? rad - Math.sqrt(rri - d * d) : rad;
                run(r, cx, cy, rad, right, bottom, j, a, b, color, true);
            }

            for (int i = 0; i < rad; i++) {
                double d = rad - (i + 0.5);
                double a = rad - Math.sqrt(rr - d * d);
                if (!(a >= split)) {
                    double b = Math.min((double)split, d < ri ? rad - Math.sqrt(rri - d * d) : rad);
                    run(r, cx, cy, rad, right, bottom, i, a, b, color, false);
                }
            }
        }
    }

    private static void innerCorner(BepRender.QuadSink r, double cx, double cy, int rad, double t, boolean right, boolean bottom, boolean round, Color color) {
        double ri = rad - t;
        if (!round) {
            px(r, cx, cy, rad, right, bottom, t, t, ri, ri, color, 1.0);
        } else {
            double rri = ri * ri;
            int split = split(rad);

            for (int j = split; j < rad; j++) {
                double d = rad - (j + 0.5);
                if (!(d >= ri)) {
                    int start = (int)Math.floor(rad - Math.sqrt(rri - d * d));
                    cell(r, cx, cy, rad, right, bottom, j, start, rad - start, color, 1.0, true);
                }
            }

            for (int i = 0; i < rad; i++) {
                double d = rad - (i + 0.5);
                if (!(d >= ri)) {
                    double b = rad - Math.sqrt(rri - d * d);
                    if (!(b >= split)) {
                        int start = (int)Math.floor(b);
                        cell(r, cx, cy, rad, right, bottom, i, start, split - start, color, 1.0, false);
                    }
                }
            }
        }
    }

    private static int split(int rad) {
        return (int)Math.ceil(rad - rad / Math.sqrt(2.0));
    }

    private static void run(
        BepRender.QuadSink r, double cx, double cy, int rad, boolean right, boolean bottom, int line, double a, double b, Color color, boolean horizontal
    ) {
        if (!(b - a <= 0.0)) {
            int i0 = (int)Math.ceil(a);
            int i1 = (int)Math.floor(b);
            if (i0 > i1) {
                cell(r, cx, cy, rad, right, bottom, line, i0 - 1, 1, color, b - a, horizontal);
            } else {
                double c0 = i0 - a;
                double c1 = b - i1;
                if (c0 > 0.002) {
                    cell(r, cx, cy, rad, right, bottom, line, i0 - 1, 1, color, c0, horizontal);
                }

                if (i1 > i0) {
                    cell(r, cx, cy, rad, right, bottom, line, i0, i1 - i0, color, 1.0, horizontal);
                }

                if (c1 > 0.002 && i1 < rad) {
                    cell(r, cx, cy, rad, right, bottom, line, i1, 1, color, c1, horizontal);
                }
            }
        }
    }

    private static void cell(
        BepRender.QuadSink r,
        double cx,
        double cy,
        int rad,
        boolean right,
        boolean bottom,
        int line,
        int start,
        int length,
        Color color,
        double cov,
        boolean horizontal
    ) {
        if (horizontal) {
            px(r, cx, cy, rad, right, bottom, start, line, length, 1.0, color, cov);
        } else {
            px(r, cx, cy, rad, right, bottom, line, start, 1.0, length, color, cov);
        }
    }

    private static void px(
        BepRender.QuadSink r, double cx, double cy, int rad, boolean right, boolean bottom, double u, double v, double uw, double vh, Color color, double cov
    ) {
        if (!(uw <= 0.0) && !(vh <= 0.0)) {
            double sx = right ? cx + rad - u - uw : cx + u;
            double sy = bottom ? cy + rad - v - vh : cy + v;
            Color c = color;
            if (cov < 1.0) {
                c = PX.set(color.r, color.g, color.b, (int)Math.round(color.a * cov));
            }

            r.quad(sx, sy, uw, vh, c);
        }
    }

    private static void shadowCorner(
        BepRender.QuadSink r, double cx, double cy, int rad, double extentX, double extentY, boolean right, boolean bottom, Color color
    ) {
        for (int i = 0; i < 5; i++) {
            GRID_X[i] = i == 0 ? 0.0 : rad + extentX * (i - 1) / 3.0;
            GRID_Y[i] = i == 0 ? 0.0 : rad + extentY * (i - 1) / 3.0;
        }

        double ax = rad + extentX;
        double ay = rad + extentY;

        for (int j = 0; j < 5; j++) {
            for (int i = 0; i < 5; i++) {
                double d = Math.sqrt(GRID_X[i] * GRID_X[i] + GRID_Y[j] * GRID_Y[j]);
                double t = 0.0;
                if (d > rad) {
                    double edge = d / Math.sqrt(GRID_X[i] * GRID_X[i] / (ax * ax) + GRID_Y[j] * GRID_Y[j] / (ay * ay));
                    t = edge > rad ? (d - rad) / (edge - rad) : 1.0;
                }

                GRID_ALPHA[j * 5 + i] = shade(color, t);
            }
        }

        for (int j = 0; j < 4; j++) {
            double qh = GRID_Y[j + 1] - GRID_Y[j];
            if (!(qh <= 0.0)) {
                int upper = (bottom ? j : j + 1) * 5;
                int lower = (bottom ? j + 1 : j) * 5;
                double qy = bottom ? cy + GRID_Y[j] : cy - GRID_Y[j + 1];

                for (int i = 0; i < 4; i++) {
                    double qw = GRID_X[i + 1] - GRID_X[i];
                    if (!(qw <= 0.0)) {
                        int west = right ? i : i + 1;
                        int east = right ? i + 1 : i;
                        double qx = right ? cx + GRID_X[i] : cx - GRID_X[i + 1];
                        r.quad(
                            qx,
                            qy,
                            qw,
                            qh,
                            V0.set(color.r, color.g, color.b, GRID_ALPHA[upper + west]),
                            V1.set(color.r, color.g, color.b, GRID_ALPHA[upper + east]),
                            V2.set(color.r, color.g, color.b, GRID_ALPHA[lower + east]),
                            V3.set(color.r, color.g, color.b, GRID_ALPHA[lower + west])
                        );
                    }
                }
            }
        }
    }

    private static int shade(Color color, double t) {
        t = MathHelper.clamp(t, 0.0, 1.0);
        return (int)Math.round(color.a * (1.0 - t * t * (3.0 - 2.0 * t)));
    }

    private static final class Paint implements BepRender.QuadSink {
        private final Color c0 = new Color();
        private final Color c1 = new Color();
        private final Color c2 = new Color();
        private final Color c3 = new Color();
        private BepRender.QuadSink out;
        private boolean field;
        private double x;
        private double y;
        private double w;
        private double h;
        private Color topLeft;
        private Color topRight;
        private Color bottomRight;
        private Color bottomLeft;
        private double from;
        private double to;

        private Paint() {
        }

        BepRender.Paint field(
            BepRender.QuadSink out, double x, double y, double w, double h, Color topLeft, Color topRight, Color bottomRight, Color bottomLeft
        ) {
            this.out = out;
            this.field = true;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.topLeft = topLeft;
            this.topRight = topRight;
            this.bottomRight = bottomRight;
            this.bottomLeft = bottomLeft;
            return this;
        }

        BepRender.Paint rows(double from, double to) {
            this.from = from;
            this.to = to;
            return this;
        }

        BepRender.Paint plain() {
            this.field = false;
            return this;
        }

        @Override
        public void quad(double qx, double qy, double width, double height, Color color) {
            double top = Math.max(qy, this.from);
            double bottom = Math.min(qy + height, this.to);
            if (!(bottom <= top)) {
                if (!this.field) {
                    this.out.quad(qx, top, width, bottom - top, color);
                } else {
                    double cover = color.a / 255.0;
                    this.out
                        .quad(
                            qx,
                            top,
                            width,
                            bottom - top,
                            this.at(this.c0, qx, top, cover),
                            this.at(this.c1, qx + width, top, cover),
                            this.at(this.c2, qx + width, bottom, cover),
                            this.at(this.c3, qx, bottom, cover)
                        );
                }
            }
        }

        private Color at(Color c, double px, double py, double cover) {
            double u = MathHelper.clamp((px - this.x) / this.w, 0.0, 1.0);
            double v = MathHelper.clamp((py - this.y) / this.h, 0.0, 1.0);
            double tl = (1.0 - u) * (1.0 - v);
            double tr = u * (1.0 - v);
            double br = u * v;
            double bl = (1.0 - u) * v;
            return c.set(
                (int)Math.round(this.topLeft.r * tl + this.topRight.r * tr + this.bottomRight.r * br + this.bottomLeft.r * bl),
                (int)Math.round(this.topLeft.g * tl + this.topRight.g * tr + this.bottomRight.g * br + this.bottomLeft.g * bl),
                (int)Math.round(this.topLeft.b * tl + this.topRight.b * tr + this.bottomRight.b * br + this.bottomLeft.b * bl),
                (int)Math.round((this.topLeft.a * tl + this.topRight.a * tr + this.bottomRight.a * br + this.bottomLeft.a * bl) * cover)
            );
        }
    }

    public interface QuadSink {
        void quad(double var1, double var3, double var5, double var7, Color var9);

        default void quad(double x, double y, double width, double height, Color topLeft, Color topRight, Color bottomRight, Color bottomLeft) {
            this.quad(x, y, width, height, topLeft);
        }

        default void disc(double x, double y, double diameter, Color color) {
        }
    }

    private static final class RendererSink implements BepRender.QuadSink {
        private GuiRenderer renderer;

        private RendererSink() {
        }

        @Override
        public void quad(double x, double y, double width, double height, Color color) {
            this.renderer.quad(x, y, width, height, color);
        }

        @Override
        public void quad(double x, double y, double width, double height, Color topLeft, Color topRight, Color bottomRight, Color bottomLeft) {
            this.renderer.quad(x, y, width, height, topLeft, topRight, bottomRight, bottomLeft);
        }

        @Override
        public void disc(double x, double y, double diameter, Color color) {
            if (!(diameter <= 0.0) && color.a > 0) {
                this.renderer.quad(x, y, diameter, diameter, GuiRenderer.CIRCLE, color);
            }
        }
    }
}
