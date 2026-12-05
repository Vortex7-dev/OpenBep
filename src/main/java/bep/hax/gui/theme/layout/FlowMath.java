package bep.hax.gui.theme.layout;

public final class FlowMath {
    private FlowMath() {
    }

    public static int wrap(double[] itemW, double available, double gap, int[] rowOut, double[] xOut) {
        int row = 0;
        double x = 0.0;
        boolean first = true;

        for (int i = 0; i < itemW.length; i++) {
            if (!first && x + itemW[i] > available) {
                row++;
                x = 0.0;
            }

            rowOut[i] = row;
            xOut[i] = x;
            x += itemW[i] + gap;
            first = false;
        }

        return itemW.length == 0 ? 0 : row + 1;
    }

    public static double rowWidth(double[] itemW, int[] rows, double[] x, int row) {
        double width = 0.0;

        for (int i = 0; i < itemW.length; i++) {
            if (rows[i] == row) {
                width = Math.max(width, x[i] + itemW[i]);
            }
        }

        return width;
    }
}
