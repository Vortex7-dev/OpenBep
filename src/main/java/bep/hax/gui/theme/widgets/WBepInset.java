package bep.hax.gui.theme.widgets;

import meteordevelopment.meteorclient.gui.utils.Cell;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;

public class WBepInset extends WContainer {
    private final double left;
    private final double top;
    private final double right;
    private final double bottom;

    public WBepInset(double left, double top, double right, double bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    public WBepInset(double margin) {
        this(margin, margin, margin, margin);
    }

    public <T extends WWidget> Cell<T> add(T widget) {
        return super.add(widget).padLeft(this.left).padTop(this.top).padRight(this.right).padBottom(this.bottom);
    }
}
