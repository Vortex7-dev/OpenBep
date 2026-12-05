package bep.hax.gui.theme.cards;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import meteordevelopment.meteorclient.gui.utils.Cell;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;

public class WCardGrid extends WContainer implements BepWidget {
    private final double cardMin;
    private final GridMath.Grid grid = new GridMath.Grid();
    private boolean[] full = new boolean[0];
    private double[] fullH = new double[0];
    private double cardH;
    private double target;

    public WCardGrid(double cardMin) {
        this.cardMin = cardMin;
    }

    public <T extends WWidget> Cell<T> add(T widget) {
        return super.add(widget).expandWidgetX().expandWidgetY();
    }

    private double gap() {
        BepGuiTheme theme = this.theme();
        return BepRender.snap(theme.scale(theme.style.geo.rowGap));
    }

    public void fit(double width, double maxHeight, double gutter) {
        for (Cell<?> cell : this.cells) {
            cell.widget().calculateSize();
        }

        this.collect();
        GridMath.arrange(width, this.theme.scale(this.cardMin), this.cardH, this.gap(), this.full, this.fullH, this.cells.size(), this.grid);
        this.target = this.grid.height > maxHeight ? Math.max(0.0, Math.floor(width - gutter)) : width;
    }

    private void collect() {
        int count = this.cells.size();
        if (this.full.length < count) {
            this.full = new boolean[count];
            this.fullH = new double[count];
        }

        this.cardH = 0.0;

        for (int i = 0; i < count; i++) {
            WWidget widget = ((Cell)this.cells.get(i)).widget();
            this.full[i] = !(widget instanceof WModuleCard);
            this.fullH[i] = widget.height;
            if (!this.full[i]) {
                this.cardH = Math.max(this.cardH, widget.height);
            }
        }
    }

    protected void onCalculateSize() {
        this.collect();
        GridMath.arrange(this.target, this.theme.scale(this.cardMin), this.cardH, this.gap(), this.full, this.fullH, this.cells.size(), this.grid);
        this.width = this.target;
        this.height = this.grid.height;
    }

    protected void onCalculateWidgetPositions() {
        for (int i = 0; i < this.cells.size(); i++) {
            Cell<?> cell = (Cell<?>)this.cells.get(i);
            cell.x = this.x + this.grid.x[i];
            cell.y = this.y + this.grid.y[i];
            cell.width = this.grid.w[i];
            cell.height = this.grid.h[i];
            cell.alignWidget();
        }
    }
}
