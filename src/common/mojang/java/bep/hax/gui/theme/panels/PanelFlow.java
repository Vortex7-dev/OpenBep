package bep.hax.gui.theme.panels;

public final class PanelFlow {
    private PanelFlow() {
    }

    public static void plan(
        double[] w, double[] h, double[] headerH, boolean[] saved, double screenW, double screenH, double top, double gap, double minBody, PanelFlow.Plan out
    ) {
        int count = w.length;
        out.size(count);
        int row = 0;
        double x = gap;
        boolean first = true;
        double tallestHeader = 0.0;

        for (int i = 0; i < count; i++) {
            out.x[i] = out.y[i] = Double.NaN;
            out.maxBody[i] = Double.POSITIVE_INFINITY;
            out.row[i] = -1;
            if (!saved[i]) {
                if (!first && x + w[i] > screenW) {
                    row++;
                    x = gap;
                }

                double px = x + w[i] > screenW ? Math.max(0.0, screenW - w[i]) : x;
                out.x[i] = px;
                out.row[i] = row;
                tallestHeader = Math.max(tallestHeader, headerH[i]);
                x = px + w[i] + gap;
                first = false;
            }
        }

        out.rows = first ? 0 : row + 1;
        out.cascade = false;
        if (out.rows != 0) {
            double rowH = (screenH - top - gap * (out.rows + 1)) / out.rows;
            if (rowH < tallestHeader + minBody) {
                cascade(w, h, saved, screenW, screenH, top, gap, out);
            } else {
                for (int ix = 0; ix < count; ix++) {
                    if (out.row[ix] >= 0) {
                        out.y[ix] = Math.round(top + gap + out.row[ix] * (rowH + gap));
                        out.maxBody[ix] = Math.floor(rowH - headerH[ix]);
                    }
                }
            }
        }
    }

    private static void cascade(double[] w, double[] h, boolean[] saved, double screenW, double screenH, double top, double gap, PanelFlow.Plan out) {
        double step = 5.0 * gap;
        double x = gap;
        double y = top + gap;

        for (int i = 0; i < w.length; i++) {
            if (!saved[i]) {
                if (x + w[i] > screenW) {
                    y += step;
                    x = Math.max(0.0, screenW - w[i] - gap);
                }

                if (y > screenH) {
                    y = Math.max(0.0, screenH / 2.0 - h[i] / 2.0);
                }

                out.x[i] = x;
                out.y[i] = y;
                out.maxBody[i] = Double.POSITIVE_INFINITY;
                x += w[i] + gap;
            }
        }

        out.cascade = true;
    }

    public static final class Plan {
        public int rows;
        public double[] x = new double[0];
        public double[] y = new double[0];
        public double[] maxBody = new double[0];
        public boolean cascade;
        private int[] row = new int[0];

        public Plan() {
        }

        private void size(int count) {
            if (this.x.length != count) {
                this.x = new double[count];
                this.y = new double[count];
                this.maxBody = new double[count];
                this.row = new int[count];
            }
        }
    }
}
