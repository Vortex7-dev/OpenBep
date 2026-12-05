package bep.hax.gui.theme.rail;

public final class RailLayout {
    public static final double MARGIN = 20.0;
    public static final double MAX_WIDTH = 1180.0;
    public static final double MAX_HEIGHT = 820.0;
    public static final double COLUMN = 190.0;
    public static final double INSET = 8.0;
    public static final double STRIP = 36.0;
    public static final double COLUMN_SHARE = 0.4;
    private static final double MARGIN_SHARE = 0.25;

    private RailLayout() {
    }

    public static void arrange(
        double screenW,
        double screenH,
        double insetLeft,
        double insetTop,
        double insetRight,
        double insetBottom,
        double unit,
        double line,
        double fieldH,
        RailLayout.Result out
    ) {
        double left = Math.min(Math.ceil(Math.max(insetLeft, 0.0)), screenW);
        double top = Math.min(Math.ceil(Math.max(insetTop, 0.0)), screenH);
        double right = Math.max(left, Math.floor(screenW - Math.max(insetRight, 0.0)));
        double bottom = Math.max(top, Math.floor(screenH - Math.max(insetBottom, 0.0)));
        double freeW = right - left;
        double freeH = bottom - top;
        double marginX = Math.floor(Math.min(20.0 * unit, freeW * 0.25 / 2.0));
        double marginY = Math.floor(Math.min(20.0 * unit, freeH * 0.25 / 2.0));
        out.w = Math.floor(Math.min(freeW - 2.0 * marginX, 1180.0 * unit));
        out.h = Math.floor(Math.min(freeH - 2.0 * marginY, 820.0 * unit));
        out.x = left + Math.floor((freeW - out.w) / 2.0);
        out.y = top + Math.floor((freeH - out.h) / 2.0);
        out.columnW = Math.floor(Math.min(190.0 * unit, out.w * 0.4));
        out.ruleX = out.x + out.columnW;
        out.ruleW = Math.min(Math.max(line, 0.0), out.w - out.columnW);
        out.contentX = out.ruleX + out.ruleW;
        out.contentW = out.x + out.w - out.contentX;
        double inset = Math.round(8.0 * unit);
        double insetY = Math.min(inset, Math.floor(out.h / 4.0));
        double insetX1 = Math.min(inset, Math.floor(out.columnW / 4.0));
        double insetX2 = Math.min(inset, Math.floor(out.contentW / 4.0));
        double floor = out.y + out.h - insetY;
        out.fieldX = out.x + insetX1;
        out.fieldW = out.columnW - 2.0 * insetX1;
        out.fieldY = out.y + insetY;
        out.fieldH = Math.max(0.0, Math.min(fieldH, out.h - 2.0 * insetY));
        out.entriesX = out.fieldX;
        out.entriesW = out.fieldW;
        out.entriesY = Math.min(out.fieldY + out.fieldH + insetY, floor);
        out.entriesH = floor - out.entriesY;
        out.stripX = out.contentX + insetX2;
        out.stripW = out.contentW - 2.0 * insetX2;
        out.stripY = out.y;
        out.stripH = Math.min((double)Math.round(36.0 * unit), out.h - insetY);
        out.rowsX = out.stripX;
        out.rowsW = out.stripW;
        out.rowsY = out.stripY + out.stripH;
        out.rowsH = floor - out.rowsY;
    }

    public static final class Result {
        public double x;
        public double y;
        public double w;
        public double h;
        public double columnW;
        public double ruleX;
        public double ruleW;
        public double contentX;
        public double contentW;
        public double fieldX;
        public double fieldY;
        public double fieldW;
        public double fieldH;
        public double entriesX;
        public double entriesY;
        public double entriesW;
        public double entriesH;
        public double stripX;
        public double stripY;
        public double stripW;
        public double stripH;
        public double rowsX;
        public double rowsY;
        public double rowsW;
        public double rowsH;

        public Result() {
        }
    }
}
