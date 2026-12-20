package bep.hax.gui.theme.layout;

import bep.hax.gui.theme.style.Geometry;

public final class TabBarLayout {
    private static final double BRAND_SIDE = 16.0;
    private static final double BRAND_RAIL = 12.0;

    private TabBarLayout() {
    }

    public static void arrange(
        Geometry.TabAnchor anchor,
        Geometry.TabFill fill,
        double screenW,
        double screenH,
        double unit,
        double pad,
        double gap,
        double margin,
        double[] itemW,
        double itemH,
        double minItemH,
        double brandW,
        double brandH,
        boolean brandTrailing,
        TabBarLayout.Result out
    ) {
        out.size(itemW.length);
        out.insetLeft = out.insetTop = out.insetRight = out.insetBottom = 0.0;
        boolean stretch = fill == Geometry.TabFill.Stretch;
        if (anchor == Geometry.TabAnchor.Left) {
            rail(stretch, screenH, unit, pad, gap, margin, itemW, itemH, minItemH, brandW, brandH, brandTrailing, out);
        } else {
            strip(anchor == Geometry.TabAnchor.Top, stretch, screenW, screenH, unit, pad, gap, margin, itemW, itemH, brandW, brandH, brandTrailing, out);
        }
    }

    private static void strip(
        boolean top,
        boolean stretch,
        double screenW,
        double screenH,
        double unit,
        double pad,
        double gap,
        double margin,
        double[] itemW,
        double itemH,
        double brandW,
        double brandH,
        boolean brandTrailing,
        TabBarLayout.Result out
    ) {
        double side = 16.0 * unit;
        double outer = stretch ? screenW : screenW - 2.0 * margin;
        double widestItem = 0.0;

        for (double w : itemW) {
            widestItem = Math.max(widestItem, w);
        }

        boolean brand = brandW > 0.0 && outer - (brandW + 2.0 * side) - pad >= widestItem;
        double lead = brand && !brandTrailing ? brandW + 2.0 * side : pad;
        double trail = brand && brandTrailing ? brandW + 2.0 * side : pad;
        int rows = FlowMath.wrap(itemW, Math.max(0.0, outer - lead - trail), gap, out.row, out.itemX);
        double widest = 0.0;

        for (int r = 0; r < rows; r++) {
            widest = Math.max(widest, FlowMath.rowWidth(itemW, out.row, out.itemX, r));
        }

        double stack = rows * itemH + Math.max(0, rows - 1) * gap;
        double content = Math.max(stack, brand ? brandH : 0.0);
        out.w = stretch ? screenW : lead + widest + trail;
        out.h = content + 2.0 * pad;
        out.x = stretch ? 0.0 : Math.max(0L, Math.round((screenW - out.w) / 2.0));
        out.y = top ? (stretch ? 0.0 : margin) : screenH - out.h - (stretch ? 0.0 : margin);
        double stackY = out.y + pad + Math.round((content - stack) / 2.0);

        for (int r = 0; r < rows; r++) {
            double indent = stretch ? 0.0 : Math.round((widest - FlowMath.rowWidth(itemW, out.row, out.itemX, r)) / 2.0);

            for (int i = 0; i < itemW.length; i++) {
                if (out.row[i] == r) {
                    out.itemX[i] = out.itemX[i] + (out.x + lead + indent);
                    out.itemY[i] = stackY + r * (itemH + gap);
                    out.itemW[i] = itemW[i];
                }
            }
        }

        out.itemH = itemH;
        out.rows = rows;
        out.brand = brand;
        out.brandX = brandTrailing ? out.x + out.w - side - brandW : out.x + side;
        out.brandY = out.y + Math.round((out.h - brandH) / 2.0);
        out.thickness = stretch ? out.h : out.h + margin;
        if (stretch) {
            if (top) {
                out.insetTop = out.h;
            } else {
                out.insetBottom = out.h;
            }
        }
    }

    private static void rail(
        boolean stretch,
        double screenH,
        double unit,
        double pad,
        double gap,
        double margin,
        double[] itemW,
        double itemH,
        double minItemH,
        double brandW,
        double brandH,
        boolean brandTrailing,
        TabBarLayout.Result out
    ) {
        int count = itemW.length;
        double side = 12.0 * unit;
        double gaps = Math.max(0, count - 1) * gap;
        double least = Math.min(minItemH, itemH);
        boolean brand = brandW > 0.0 && (!stretch || brandH + 2.0 * side + pad + count * least + gaps <= screenH);
        double lead = brand && !brandTrailing ? brandH + 2.0 * side : pad;
        double trail = brand && brandTrailing ? brandH + 2.0 * side : pad;
        double widest = brand ? brandW : 0.0;

        for (double w : itemW) {
            widest = Math.max(widest, w);
        }

        double h = itemH;
        if (stretch && count > 0) {
            double room = Math.floor((screenH - lead - trail - gaps) / count);
            if (room < itemH) {
                h = Math.max(least, room);
            }
        }

        out.w = widest + 2.0 * pad;
        out.h = stretch ? screenH : lead + count * h + gaps + trail;
        out.x = stretch ? 0.0 : margin;
        out.y = stretch ? 0.0 : Math.max(0L, Math.round((screenH - out.h) / 2.0));

        for (int i = 0; i < count; i++) {
            out.itemX[i] = out.x + pad;
            out.itemY[i] = out.y + lead + i * (h + gap);
            out.itemW[i] = widest;
        }

        out.itemH = h;
        out.rows = count;
        out.brand = brand;
        out.brandX = out.x + pad;
        out.brandY = brandTrailing ? out.y + out.h - side - brandH : out.y + side;
        out.thickness = stretch ? out.w : out.w + margin;
        if (stretch) {
            out.insetLeft = out.w;
        }
    }

    public static final class Result {
        public double x;
        public double y;
        public double w;
        public double h;
        public double itemH;
        public double[] itemX = new double[0];
        public double[] itemY = new double[0];
        public double[] itemW = new double[0];
        public boolean brand;
        public double brandX;
        public double brandY;
        public int rows;
        public double thickness;
        public double insetLeft;
        public double insetTop;
        public double insetRight;
        public double insetBottom;
        private int[] row = new int[0];

        public Result() {
        }

        private void size(int count) {
            if (this.itemX.length != count) {
                this.itemX = new double[count];
                this.itemY = new double[count];
                this.itemW = new double[count];
                this.row = new int[count];
            }
        }
    }
}
