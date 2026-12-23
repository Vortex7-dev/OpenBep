package bep.hax.gui.theme.compact;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepLayer;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.Session;
import bep.hax.gui.theme.anim.Intro;
import bep.hax.gui.theme.anim.Motion;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.utils.Cell;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.gui.widgets.containers.WView;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.utils.Utils;

public class WCompactColumn extends WContainer implements BepWidget {
    private final CompactModulesScreen screen;
    private final CompactTheme compact;
    private final CompactLayout.Result layout = new CompactLayout.Result();
    private final Intro intro = new Intro();
    public WTextBox search;
    private Cell<WTextBox> searchCell;
    private WView view;
    private Cell<WView> viewCell;

    WCompactColumn(CompactModulesScreen screen, CompactTheme compact) {
        this.screen = screen;
        this.compact = compact;
    }

    public void init() {
        this.searchCell = this.add(this.theme.textBox("", "Search modules...")).expandX().top();
        this.search = (WTextBox)this.searchCell.widget();
        this.list();
    }

    public WView list() {
        if (this.viewCell != null) {
            this.remove(this.viewCell);
        }

        this.viewCell = this.add(this.theme.view()).expandX().top();
        this.view = (WView)this.viewCell.widget();
        this.view.spacing = this.style().geo.rowGap;
        return this.view;
    }

    public WView view() {
        return this.view;
    }

    private boolean right() {
        return this.compact.dockSide.get() == CompactTheme.DockSide.Right;
    }

    public void calculateSize() {
        BepGuiTheme theme = this.theme();
        Session session = theme.session;
        this.search.calculateSize();
        double keepH = this.screen.helpHeight();
        CompactLayout.column(
            Utils.getWindowWidth(),
            Utils.getWindowHeight(),
            session.insetLeft,
            session.insetTop,
            session.insetRight,
            session.insetBottom,
            theme.scale(1.0),
            theme.hairline(),
            ((Integer)this.compact.columnWidth.get()).intValue(),
            this.right(),
            this.search.height,
            this.screen.helpWidth(),
            keepH,
            this.layout
        );
        this.view.maxHeight = this.layout.listH;
        super.calculateSize();
    }

    protected void onCalculateSize() {
        this.width = this.layout.w;
        this.height = this.layout.h;
    }

    protected void onCalculateWidgetPositions() {
        this.x = this.layout.x;
        this.y = this.layout.y;
        place(this.searchCell, this.layout.fieldX, this.layout.fieldY, this.layout.fieldW, this.layout.fieldH);
        place(this.viewCell, this.layout.listX, this.layout.listY, this.layout.listW, this.layout.listH);
    }

    private static void place(Cell<?> cell, double x, double y, double w, double h) {
        cell.x = x;
        cell.y = y;
        cell.width = w;
        cell.height = h;
        cell.alignWidget();
    }

    public boolean render(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        if (!this.visible) {
            return true;
        } else {
            BepGuiTheme theme = this.theme();
            Motion m = theme.motion;
            theme.backdrop(renderer);
            if (this.intro.kind < 0) {
                Session session = theme.session;
                this.intro.arm(m, theme.style.motion, session.pageTime, session.pageFrame, session.pageFull, true, this.staggerAt(this.x, this.y), 0);
            }

            boolean layer = BepLayer.begin(renderer, theme, this.x, this.y, this.width, this.height, this.intro.alpha(m, theme.style.motion));
            boolean hidden = super.render(renderer, mouseX, mouseY, delta);
            if (layer) {
                BepLayer.end(renderer, theme);
            }

            return hidden;
        }
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepPaint.dock(this.sink(renderer), theme.tones, this.x, this.y, this.width, this.height, theme.hairline(), this.right());
    }
}
