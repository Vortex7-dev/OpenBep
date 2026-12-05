package bep.hax.gui.theme.cards;

import bep.hax.gui.theme.layout.FlowMath;

public final class GridMath {
    public static final double MARGIN = 24.0;
    public static final double MAX_WIDTH = 1400.0;
    public static final double GAP = 12.0;
    public static final double BOTTOM = 16.0;
    public static final double SEARCH = 220.0;
    public static final double CHIP_GAP = 8.0;
    public static final double COMFORTABLE_MIN = 220.0;
    public static final double DENSE_MIN = 170.0;
    private static final double MARGIN_SHARE = 0.25;
    private static final double GAP_SHARE = 0.125;

    private GridMath() {
    }

    public static int columns(double width, double cardMin, double gap) {
        return width > 0.0 && cardMin > 0.0 ? Math.max(1, (int)Math.floor((width + gap) / (cardMin + gap) + 1.0E-9)) : 1;
    }

    public static void arrange(double width, double cardMin, double cardH, double gap, boolean[] full, double[] fullH, int count, GridMath.Grid out) {
        if (out.x.length < count) {
            out.x = new double[count];
            out.y = new double[count];
            out.w = new double[count];
            out.h = new double[count];
        }

        int columns = columns(width, cardMin, gap);
        double pitch = (width + gap) / columns;
        out.columns = columns;
        out.count = count;
        double y = 0.0;
        int column = 0;

        for (int i = 0; i < count; i++) {
            if (full[i]) {
                if (column > 0) {
                    y += cardH + gap;
                    column = 0;
                }

                out.x[i] = 0.0;
                out.y[i] = y;
                out.w[i] = width;
                out.h[i] = fullH[i];
                y += fullH[i] + gap;
            } else {
                double left = Math.round(column * pitch);
                out.x[i] = left;
                out.y[i] = y;
                out.w[i] = Math.round((column + 1) * pitch - gap) - left;
                out.h[i] = cardH;
                if (++column == columns) {
                    y += cardH + gap;
                    column = 0;
                }
            }
        }

        if (column > 0) {
            y += cardH + gap;
        }

        out.height = count == 0 ? 0.0 : y - gap;
    }

    public static void page(
        double screenW,
        double screenH,
        double insetLeft,
        double insetTop,
        double insetRight,
        double insetBottom,
        double unit,
        double[] chipW,
        double chipH,
        double searchH,
        GridMath.Page out
    ) {
        int count = chipW.length;
        if (out.chipX.length < count) {
            out.chipX = new double[count];
            out.chipY = new double[count];
            out.chipRow = new int[count];
            out.flowX = new double[count];
        }

        double left = Math.min(Math.ceil(Math.max(insetLeft, 0.0)), screenW);
        double top = Math.min(Math.ceil(Math.max(insetTop, 0.0)), screenH);
        double right = Math.max(left, Math.floor(screenW - Math.max(insetRight, 0.0)));
        double bottom = Math.max(top, Math.floor(screenH - Math.max(insetBottom, 0.0)));
        double freeW = right - left;
        double freeH = bottom - top;
        double margin = Math.floor(Math.min(24.0 * unit, freeW * 0.25 / 2.0));
        double gapY = Math.floor(Math.min(12.0 * unit, freeH * 0.125));
        double bottomGap = Math.floor(Math.min(16.0 * unit, freeH * 0.125));
        double chipGap = Math.round(8.0 * unit);
        out.w = Math.floor(Math.min(freeW - 2.0 * margin, 1400.0 * unit));
        out.x = left + Math.floor((freeW - out.w) / 2.0);
        out.top = Math.min(top + gapY, bottom);
        double widest = 0.0;

        for (int i = 0; i < count; i++) {
            widest = Math.max(widest, chipW[i]);
        }

        double searchW = Math.min((double)Math.round(220.0 * unit), out.w);
        out.inline = out.w - searchW - chipGap >= widest;
        double lineH = out.inline ? Math.max(chipH, searchH) : chipH;
        double chipsTop = out.inline ? out.top : out.top + searchH + chipGap;
        double available = out.inline ? out.w - searchW - chipGap : out.w;
        out.chipRows = FlowMath.wrap(chipW, available, chipGap, out.chipRow, out.flowX);

        for (int i = 0; i < count; i++) {
            out.chipX[i] = out.x + out.flowX[i];
            out.chipY[i] = chipsTop + out.chipRow[i] * (lineH + chipGap) + Math.floor((lineH - chipH) / 2.0);
        }

        if (out.inline) {
            out.searchW = searchW;
            out.searchX = out.x + out.w - searchW;
            out.searchY = out.top + Math.floor((lineH - searchH) / 2.0);
        } else {
            out.searchW = out.w;
            out.searchX = out.x;
            out.searchY = out.top;
        }

        double toolbarBottom = out.chipRows == 0 ? out.top + searchH : chipsTop + out.chipRows * lineH + (out.chipRows - 1) * chipGap;
        out.toolbarH = toolbarBottom - out.top;
        out.gridY = Math.min(toolbarBottom + gapY, bottom);
        out.gridH = Math.max(0.0, bottom - bottomGap - out.gridY);
    }

    public static final class Grid {
        public int columns;
        public int count;
        public double height;
        public double[] x = new double[0];
        public double[] y = new double[0];
        public double[] w = new double[0];
        public double[] h = new double[0];

        public Grid() {
        }
    }

    public static final class Page {
        public double x;
        public double w;
        public double top;
        public double toolbarH;
        public double searchX;
        public double searchY;
        public double searchW;
        public boolean inline;
        public double[] chipX = new double[0];
        public double[] chipY = new double[0];
        public int[] chipRow = new int[0];
        public int chipRows;
        public double gridY;
        public double gridH;
        private double[] flowX = new double[0];

        public Page() {
        }
    }
}
