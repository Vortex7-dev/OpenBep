package bep.hax.gui.theme.command;

import bep.hax.gui.theme.layout.FlowMath;
import bep.hax.gui.theme.layout.StateCodec;
import java.util.Base64;
import java.util.List;

public final class CommandModel {
    public static final int RECENT = 8;
    public static final int WHEEL_ROWS = 3;
    public static final double WIDTH = 560.0;
    public static final double MARGIN = 16.0;
    public static final double INSET = 8.0;
    public static final double LINE = 2.0;
    public static final double LINE_GAP = 2.0;
    public static final double CHIP_GAP = 6.0;
    public static final double GAP = 8.0;
    public static final double FOOTER_GAP = 4.0;
    public static final double FOOTER = 26.0;
    public static final double ROW = 34.0;
    public static final double TOP_SHARE = 0.18;
    private boolean[] selectable = new boolean[0];
    private int count;
    private int selected = -1;
    private int top;
    private int rows;

    public CommandModel() {
    }

    public void fill(boolean[] selectable, int count, int keep, int top) {
        if (this.selectable.length < count) {
            this.selectable = new boolean[count];
        }

        System.arraycopy(selectable, 0, this.selectable, 0, count);
        this.count = count;
        this.top = top;
        this.selected = this.nearest(keep < 0 ? 0 : Math.min(keep, count - 1));
        this.clampTop();
        this.follow();
    }

    public void rows(int rows) {
        rows = Math.max(rows, 0);
        if (rows != this.rows) {
            this.rows = rows;
            this.clampTop();
            this.follow();
        }
    }

    public void advance(int step) {
        if (this.count != 0) {
            int direction = step < 0 ? -1 : 1;

            for (int n = Math.abs(step); n > 0; n--) {
                int start = this.selected < 0 ? (direction > 0 ? this.count - 1 : 0) : this.selected;
                int i = start;

                do {
                    i = Math.floorMod(i + direction, this.count);
                } while (!this.selectable[i] && i != start);

                if (!this.selectable[i]) {
                    return;
                }

                this.selected = i;
            }

            this.follow();
        }
    }

    public boolean select(int index) {
        if (index >= 0 && index < this.count && this.selectable[index] && index != this.selected) {
            this.selected = index;
            this.follow();
            return true;
        } else {
            return false;
        }
    }

    public void scroll(int rows) {
        this.top += rows;
        this.clampTop();
    }

    public boolean reveal() {
        int before = this.top;
        this.follow();
        return this.top != before;
    }

    public int count() {
        return this.count;
    }

    public int selected() {
        return this.selected;
    }

    public int top() {
        return this.top;
    }

    public int end() {
        return Math.min(this.count, this.top + this.rows);
    }

    public int rows() {
        return this.rows;
    }

    public boolean selectable(int index) {
        return index >= 0 && index < this.count && this.selectable[index];
    }

    private int nearest(int from) {
        for (int i = Math.max(from, 0); i < this.count; i++) {
            if (this.selectable[i]) {
                return i;
            }
        }

        for (int ix = Math.min(from, this.count) - 1; ix >= 0; ix--) {
            if (this.selectable[ix]) {
                return ix;
            }
        }

        return -1;
    }

    private void clampTop() {
        this.top = Math.max(0, Math.min(this.top, this.count - this.rows));
    }

    private void follow() {
        if (this.selected >= 0 && this.rows != 0) {
            if (this.selected < this.top) {
                this.top = this.selected;

                while (this.top > 0 && !this.selectable[this.top - 1] && this.selected - (this.top - 1) < this.rows) {
                    this.top--;
                }
            } else if (this.selected >= this.top + this.rows) {
                this.top = this.selected - this.rows + 1;
            }

            this.clampTop();
        }
    }

    public static int fit(double room, double rowH, int wanted) {
        int fit = rowH > 0.0 ? (int)Math.floor(room / rowH + 1.0E-9) : wanted;
        return Math.max(1, Math.min(Math.max(wanted, 1), fit));
    }

    public static boolean holdsModules(String clipboard) {
        if (clipboard == null) {
            return false;
        } else {
            try {
                byte[] data = Base64.getDecoder().decode(clipboard.trim());
                return data.length > 2 && data[0] == 31 && (data[1] & 255) == 139;
            } catch (IllegalArgumentException ignored) {
                return false;
            }
        }
    }

    public static void remember(List<String> recent, String name) {
        StateCodec.push(recent, name, 8);
    }

    public static void slab(
        double screenW,
        double screenH,
        double left,
        double top,
        double right,
        double bottom,
        double unit,
        double line,
        double fieldH,
        double[] chipW,
        double chipH,
        double rowH,
        int wanted,
        CommandModel.Slab out
    ) {
        double freeW = Math.max(0.0, screenW - left - right);
        double freeH = Math.max(0.0, screenH - top - bottom);
        double marginX = Math.min(16.0 * unit, freeW / 8.0);
        double marginY = Math.min(16.0 * unit, freeH / 8.0);
        out.w = Math.max(0.0, Math.floor(Math.min(560.0 * unit, freeW - 2.0 * marginX)));
        out.x = Math.round(left + (freeW - out.w) / 2.0);
        double inset = Math.round(8.0 * unit);
        out.contentX = out.x + inset;
        out.contentW = Math.max(0.0, out.w - 2.0 * inset);
        int chips = chipW.length;
        out.size(chips);
        double chipGap = Math.round(6.0 * unit);
        out.chipRows = FlowMath.wrap(chipW, out.contentW, chipGap, out.chipRow, out.chipOff);
        out.fieldH = fieldH;
        out.lineH = Math.max(line, Math.rint(2.0 * unit));
        out.rowH = rowH;
        out.footerH = Math.round(26.0 * unit);
        out.chipsH = out.chipRows == 0 ? 0.0 : out.chipRows * chipH + (out.chipRows - 1) * chipGap;
        double lineY = inset + fieldH + Math.round(2.0 * unit);
        double chipsY = lineY + out.lineH + Math.round(8.0 * unit);
        double listY = chipsY + (out.chipRows == 0 ? 0.0 : out.chipsH + Math.round(8.0 * unit));
        double footerGap = Math.round(4.0 * unit);
        double fixed = listY + footerGap + out.footerH;
        double topMin = top + marginY;
        double bottomLimit = screenH - bottom - marginY;
        out.rows = fit(bottomLimit - topMin - fixed, rowH, wanted);
        out.listH = out.rows * rowH;
        out.h = fixed + out.listH;
        double preferred = Math.max(topMin, (double)Math.round(screenH * 0.18));
        out.y = Math.round(Math.max(topMin, Math.min(preferred, bottomLimit - out.h)));
        out.fieldY = out.y + inset;
        out.lineY = out.y + lineY;
        out.chipsY = out.y + chipsY;
        out.listY = out.y + listY;
        out.footerY = out.listY + out.listH + footerGap;

        for (int i = 0; i < chips; i++) {
            out.chipX[i] = out.contentX + Math.round(out.chipOff[i]);
            out.chipY[i] = out.chipsY + out.chipRow[i] * (chipH + chipGap);
        }
    }

    public static final class Slab {
        public double x;
        public double y;
        public double w;
        public double h;
        public double contentX;
        public double contentW;
        public double fieldY;
        public double fieldH;
        public double lineY;
        public double lineH;
        public double chipsY;
        public double chipsH;
        public double[] chipX = new double[0];
        public double[] chipY = new double[0];
        public int chipRows;
        public double listY;
        public double listH;
        public double rowH;
        public int rows;
        public double footerY;
        public double footerH;
        private int[] chipRow = new int[0];
        private double[] chipOff = new double[0];

        public Slab() {
        }

        private void size(int chips) {
            if (this.chipX.length < chips) {
                this.chipX = new double[chips];
                this.chipY = new double[chips];
                this.chipRow = new int[chips];
                this.chipOff = new double[chips];
            }
        }
    }
}
