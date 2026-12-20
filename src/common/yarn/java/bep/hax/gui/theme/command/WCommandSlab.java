package bep.hax.gui.theme.command;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepLayer;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepPlatform;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.Session;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Intro;
import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.style.BepStyle;
import bep.hax.gui.theme.style.Geometry;
import bep.hax.gui.theme.style.MotionSpec;
import bep.hax.gui.theme.style.Tones;
import bep.hax.gui.theme.widgets.WBepChip;
import bep.hax.util.Lang;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.utils.Cell;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.utils.Utils;

public class WCommandSlab extends WContainer implements BepWidget {
    private final CommandModulesScreen screen;
    private final CommandTheme command;
    private final CommandModel.Slab layout = new CommandModel.Slab();
    private final Intro intro = new Intro();
    private final List<Cell<WBepChip>> chipCells = new ArrayList<>();
    private double[] chipWidths = new double[0];
    public WTextBox search;
    public WCommandList list;
    private Cell<WTextBox> searchCell;
    private WCommandSlab.WChips chips;
    private Cell<WCommandSlab.WChips> chipsCell;
    private Cell<WCommandList> listCell;
    private final String[] hints = new String[3];
    private final double[] hintWidths = new double[3];
    private int shownHints;
    private double line = 1.0;
    private double shownH;

    WCommandSlab(CommandModulesScreen screen, CommandTheme command) {
        this.screen = screen;
        this.command = command;
    }

    public void init() {
        this.searchCell = this.add(this.theme.textBox("", "Search modules...")).expandX();
        this.search = (WTextBox)this.searchCell.widget();
        this.chips = new WCommandSlab.WChips();
        this.chipsCell = this.add(this.chips);
        this.list = new WCommandList(this.screen);
        this.listCell = this.add(this.list).expandX();
    }

    public void clearChips() {
        for (Cell<WBepChip> cell : this.chipCells) {
            this.chips.remove(cell);
        }

        this.chipCells.clear();
    }

    public WBepChip chip(String text) {
        Cell<WBepChip> cell = this.chips.add(this.theme().chip(text));
        this.chipCells.add(cell);
        return (WBepChip)cell.widget();
    }

    private double rowHeight(BepGuiTheme theme) {
        double text = theme.textHeight() + 2.0 * theme.scale(theme.style.geo.rowPad);
        return Math.max(BepRender.snap(theme.scale(34.0)), Math.ceil(text));
    }

    public void calculateSize() {
        BepGuiTheme theme = this.theme();
        Session session = theme.session;
        Geometry.TabAnchor anchor = theme.style.geo.tabAnchor;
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
        double left = anchor == Geometry.TabAnchor.Left ? session.barThickness : session.insetLeft;
        double top = anchor == Geometry.TabAnchor.Top ? session.barThickness : session.insetTop;
        double rowH = this.rowHeight(theme);
        CommandModel.slab(
            Utils.getWindowWidth(),
            Utils.getWindowHeight(),
            left,
            top,
            session.insetRight,
            this.screen.bottomReserve(),
            theme.scale(1.0),
            theme.hairline(),
            this.search.height,
            this.chipWidths,
            chipH,
            rowH,
            (Integer)this.command.resultRows.get(),
            this.layout
        );
        this.list.fit(this.layout.rows, rowH);
        super.calculateSize();
    }

    protected void onCalculateSize() {
        BepGuiTheme theme = this.theme();
        this.width = this.layout.w;
        this.height = this.layout.h;
        this.hints[0] = Lang.ui("Enter - toggle");
        this.hints[1] = Lang.ui("Tab - settings");
        this.hints[2] = Lang.ui("Esc - close");
        double gap = theme.scale(16.0);
        double used = 0.0;
        this.shownHints = 0;

        for (int i = 0; i < this.hints.length; i++) {
            this.hintWidths[i] = theme.textWidth(this.hints[i]);
            used += (i > 0 ? gap : 0.0) + this.hintWidths[i];
            if (used > this.layout.contentW) {
                break;
            }

            this.shownHints = i + 1;
        }
    }

    protected void onCalculateWidgetPositions() {
        this.x = this.layout.x;
        this.y = this.layout.y;
        place(this.searchCell, this.layout.contentX, this.layout.fieldY, this.layout.contentW, this.layout.fieldH);
        place(this.chipsCell, this.layout.contentX, this.layout.chipsY, this.layout.contentW, this.layout.chipsH);
        place(this.listCell, this.layout.contentX, this.layout.listY, this.layout.contentW, this.layout.listH);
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
            BepStyle st = theme.style;
            MotionSpec spec = st.motion;
            Motion m = theme.motion;
            if (!this.search.isFocused() && BepPlatform.screen() == this.screen) {
                this.search.setFocused(true);
            }

            theme.backdrop(renderer);
            if (this.intro.kind < 0) {
                Session session = theme.session;
                this.intro.arm(m, spec, session.pageTime, session.pageFrame, session.pageFull, true, 0.0, 0);
                if (this.intro.kind == 2) {
                    this.line = 0.0;
                }
            }

            this.line = Ease.ramp(this.line, 1.0, m.moveDt(), spec.lineSeconds);
            double unrolled = this.intro.kind == 2 ? Ease.apply(spec.revealCurve, m.travel(this.intro.start, 0.0, spec.revealSeconds)) : 1.0;
            double fixedH = this.layout.lineY + this.layout.lineH - this.y;
            double visibleH = unrolled >= 1.0 ? this.height : BepRender.snap(fixedH + (this.height - fixedH) * unrolled);
            this.shownH = visibleH;
            double blur = theme.scale(st.geo.shadowBlur);
            double drop = theme.scale(st.geo.shadowDrop);
            double reach = 1.6 * blur + drop;
            boolean layer = BepLayer.begin(
                renderer, theme, this.x - reach, this.y - reach, this.width + 2.0 * reach, visibleH + 2.0 * reach, this.intro.alpha(m, spec)
            );
            BepPaint.windowShadow(
                this.sink(renderer),
                st,
                theme.tones,
                this.x,
                this.y,
                this.width,
                visibleH,
                theme.windowRadius(),
                blur,
                drop,
                1.0,
                (Boolean)theme.windowShadow.get()
            );
            boolean unrolling = visibleH < this.height;
            if (unrolling) {
                renderer.scissorStart(this.x, this.y, this.width, visibleH);
            }

            boolean hidden = super.render(renderer, mouseX, mouseY, delta);
            if (unrolling) {
                renderer.scissorEnd();
            }

            if (layer) {
                BepLayer.end(renderer, theme);
            }

            return hidden;
        }
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepStyle st = theme.style;
        Tones t = theme.tones;
        BepRender.QuadSink s = this.sink(renderer);
        double radius = theme.windowRadius();
        BepPaint.frame(s, t, this.x, this.y, this.width, this.shownH, radius, theme.hairline());
        double corner = theme.radius();
        double lineW = Math.max(0.0, this.layout.contentW - 2.0 * corner);
        BepPaint.underline(
            s, t, this.layout.contentX + corner, this.layout.lineY, BepRender.snap(lineW * Ease.apply(st.motion.lineCurve, this.line)), this.layout.lineH
        );
        BepPaint.rule(s, t, this.layout.contentX, this.layout.footerY, this.layout.contentW, theme.hairline());
        double gap = theme.scale(16.0);
        double hx = this.layout.contentX;
        double hy = this.layout.footerY + BepRender.snap((this.layout.footerH - theme.textHeight()) / 2.0);

        for (int i = 0; i < this.shownHints; i++) {
            renderer.text(this.hints[i], hx, hy, t.textDim, false);
            hx += this.hintWidths[i] + gap;
        }
    }

    private final class WChips extends WContainer {
        private WChips() {
        }

        protected void onCalculateSize() {
            this.width = WCommandSlab.this.layout.contentW;
            this.height = WCommandSlab.this.layout.chipsH;
        }

        protected void onCalculateWidgetPositions() {
            for (int i = 0; i < WCommandSlab.this.chipCells.size(); i++) {
                Cell<WBepChip> cell = WCommandSlab.this.chipCells.get(i);
                WCommandSlab.place(
                    cell,
                    WCommandSlab.this.layout.chipX[i],
                    WCommandSlab.this.layout.chipY[i],
                    ((WBepChip)cell.widget()).width,
                    ((WBepChip)cell.widget()).height
                );
            }
        }
    }
}
