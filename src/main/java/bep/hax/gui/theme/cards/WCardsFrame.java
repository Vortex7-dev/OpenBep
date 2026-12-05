package bep.hax.gui.theme.cards;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepLayer;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.Session;
import bep.hax.gui.theme.anim.Intro;
import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.widgets.WBepChip;
import bep.hax.gui.theme.widgets.WBepView;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.utils.Cell;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.utils.Utils;
import net.minecraft.world.item.ItemStack;

public class WCardsFrame extends WContainer implements BepWidget {
    private static final double FADE_MARGIN = 8.0;
    private final CardsModulesScreen screen;
    private final GridMath.Page page = new GridMath.Page();
    private final Intro intro = new Intro();
    private final List<Cell<WBepChip>> chipCells = new ArrayList<>();
    private double[] chipWidths = new double[0];
    public WTextBox search;
    private Cell<WTextBox> searchCell;
    private WCardsFrame.WToolbar toolbar;
    private Cell<WCardsFrame.WToolbar> toolbarCell;
    private WCardsFrame.WGridView view;
    private Cell<WCardsFrame.WGridView> viewCell;
    private WCardGrid grid;

    WCardsFrame(CardsModulesScreen screen) {
        this.screen = screen;
    }

    public void init() {
        this.toolbar = new WCardsFrame.WToolbar();
        this.toolbarCell = this.add(this.toolbar);
        this.searchCell = this.toolbar.add(this.theme.textBox("", "Search modules...")).expandX();
        this.search = (WTextBox)this.searchCell.widget();
    }

    public void clearChips() {
        for (Cell<WBepChip> cell : this.chipCells) {
            this.toolbar.remove(cell);
        }

        this.chipCells.clear();
    }

    public WBepChip chip(String text, ItemStack icon) {
        Cell<WBepChip> cell = this.toolbar.add(this.theme().chip(text, icon));
        this.chipCells.add(cell);
        return (WBepChip)cell.widget();
    }

    public WCardGrid grid(double cardMin) {
        if (this.viewCell != null) {
            this.remove(this.viewCell);
        }

        this.view = new WCardsFrame.WGridView();
        this.viewCell = this.add(this.view).expandX().top();
        this.grid = (WCardGrid)this.view.add(new WCardGrid(cardMin)).expandX().widget();
        return this.grid;
    }

    public void calculateSize() {
        BepGuiTheme theme = this.theme();
        Session session = theme.session;
        int count = this.chipCells.size();
        if (this.chipWidths.length != count) {
            this.chipWidths = new double[count];
        }

        double chipH = 0.0;

        for (int i = 0; i < count; i++) {
            WBepChip chip = (WBepChip)this.chipCells.get(i).widget();
            chip.calculateSize();
            this.chipWidths[i] = chip.width;
            chipH = Math.max(chipH, chip.height);
        }

        this.search.calculateSize();
        GridMath.page(
            Utils.getWindowWidth(),
            Utils.getWindowHeight(),
            session.insetLeft,
            session.insetTop,
            session.insetRight,
            session.insetBottom + this.screen.helpHeight(),
            theme.scale(1.0),
            this.chipWidths,
            chipH,
            this.search.height,
            this.page
        );
        this.view.maxHeight = this.page.gridH;
        this.grid.fit(this.page.w, this.page.gridH, this.view.gutter());
        super.calculateSize();
    }

    protected void onCalculateSize() {
        this.width = this.page.w;
        this.height = this.page.gridY + this.page.gridH - this.page.top;
    }

    protected void onCalculateWidgetPositions() {
        this.x = this.page.x;
        this.y = this.page.top;
        place(this.toolbarCell, this.page.x, this.page.top, this.page.w, this.page.toolbarH);
        place(this.viewCell, this.page.x, this.page.gridY, this.page.w, this.page.gridH);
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
                this.intro.arm(m, theme.style.motion, session.pageTime, session.pageFrame, session.pageFull, true, 0.0, 0);
            }

            double margin = theme.scale(8.0);
            boolean layer = BepLayer.begin(
                renderer,
                theme,
                this.x - margin,
                this.y - margin,
                this.width + 2.0 * margin,
                this.height + 2.0 * margin,
                this.intro.alpha(m, theme.style.motion)
            );
            boolean hidden = super.render(renderer, mouseX, mouseY, delta);
            if (layer) {
                BepLayer.end(renderer, theme);
            }

            return hidden;
        }
    }

    private static final class WGridView extends WBepView {
        private WGridView() {
        }

        double gutter() {
            return this.handleWidth() * 2.0;
        }
    }

    private final class WToolbar extends WContainer {
        private WToolbar() {
        }

        protected void onCalculateSize() {
            this.width = WCardsFrame.this.page.w;
            this.height = WCardsFrame.this.page.toolbarH;
        }

        protected void onCalculateWidgetPositions() {
            WCardsFrame.place(
                WCardsFrame.this.searchCell,
                WCardsFrame.this.page.searchX,
                WCardsFrame.this.page.searchY,
                WCardsFrame.this.page.searchW,
                WCardsFrame.this.search.height
            );

            for (int i = 0; i < WCardsFrame.this.chipCells.size(); i++) {
                Cell<WBepChip> cell = WCardsFrame.this.chipCells.get(i);
                WCardsFrame.place(
                    cell, WCardsFrame.this.page.chipX[i], WCardsFrame.this.page.chipY[i], ((WBepChip)cell.widget()).width, ((WBepChip)cell.widget()).height
                );
            }
        }
    }
}
