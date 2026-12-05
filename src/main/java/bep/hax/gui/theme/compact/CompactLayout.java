package bep.hax.gui.theme.compact;

import java.util.List;

public final class CompactLayout {
    public static final int MIN_WIDTH = 180;
    public static final int MAX_WIDTH = 360;

    private CompactLayout() {
    }

    public static void column(
        double screenW,
        double screenH,
        double insetLeft,
        double insetTop,
        double insetRight,
        double insetBottom,
        double unit,
        double line,
        double widthUnits,
        boolean right,
        double fieldH,
        double keepW,
        double keepH,
        CompactLayout.Result out
    ) {
        double left = Math.min(Math.ceil(Math.max(insetLeft, 0.0)), screenW);
        double top = Math.min(Math.ceil(Math.max(insetTop, 0.0)), screenH);
        double edge = Math.max(left, Math.floor(screenW - Math.max(insetRight, 0.0)));
        double bottom = Math.max(top, Math.floor(screenH - Math.max(insetBottom, 0.0)));
        out.w = Math.min(Math.floor(Math.max(widthUnits, 0.0) * unit), edge - left);
        out.x = right ? edge - out.w : left;
        out.y = top;
        boolean meets = keepW > 0.0 && keepH > 0.0 && out.w > 0.0 && out.x < left + keepW;
        double floor = meets ? Math.max(top, Math.floor(bottom - keepH)) : bottom;
        out.h = floor - top;
        out.ruleW = Math.min(Math.max(line, 0.0), out.w);
        out.ruleX = right ? out.x : out.x + out.w - out.ruleW;
        double contentX = right ? out.x + out.ruleW : out.x;
        double contentW = out.w - out.ruleW;
        out.fieldX = contentX;
        out.fieldW = contentW;
        out.fieldY = out.y;
        out.fieldH = Math.max(0.0, Math.min((double)Math.round(fieldH), out.h));
        out.listX = contentX;
        out.listW = contentW;
        out.listY = out.fieldY + out.fieldH;
        out.listH = out.y + out.h - out.listY;
    }

    public static boolean toggle(List<String> open, String key, boolean singleOpen) {
        if (open.remove(key)) {
            return false;
        } else {
            if (singleOpen) {
                open.clear();
            }

            open.add(key);
            return true;
        }
    }

    public static final class Result {
        public double x;
        public double y;
        public double w;
        public double h;
        public double ruleX;
        public double ruleW;
        public double fieldX;
        public double fieldY;
        public double fieldW;
        public double fieldH;
        public double listX;
        public double listY;
        public double listW;
        public double listH;

        public Result() {
        }
    }
}
