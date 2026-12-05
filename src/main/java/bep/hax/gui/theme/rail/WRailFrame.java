package bep.hax.gui.theme.rail;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepLayer;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.Session;
import bep.hax.gui.theme.anim.Glide;
import bep.hax.gui.theme.anim.Intro;
import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.layout.TextFit;
import bep.hax.gui.theme.style.BepStyle;
import bep.hax.gui.theme.style.MotionSpec;
import bep.hax.gui.theme.style.Tones;
import bep.hax.gui.theme.widgets.WBepView;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.utils.Cell;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.gui.widgets.containers.WView;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.utils.Utils;

public class WRailFrame extends WContainer implements BepWidget {
    private static final double SIDE = 12.0;
    private static final double GAP = 8.0;
    private final RailModulesScreen screen;
    private final RailLayout.Result layout = new RailLayout.Result();
    private final Intro intro = new Intro();
    public WTextBox search;
    public WRailFrame.WEntries entries;
    private WView rows;
    private Cell<WTextBox> searchCell;
    private Cell<WRailFrame.WEntries> entriesCell;
    private Cell<WView> rowsCell;
    private String heading = "";
    private String shownHeading = "";
    private String tally;
    private WRailCategory counted;
    private double headingWidth;
    private String measuredCount;
    private double countWidth;

    WRailFrame(RailModulesScreen screen) {
        this.screen = screen;
    }

    public void init() {
        this.searchCell = this.add(this.theme.textBox("", "Search modules...")).expandX().top();
        this.search = (WTextBox)this.searchCell.widget();
        this.entries = new WRailFrame.WEntries();
        this.entriesCell = this.add(this.entries).expandX().top();
        this.entries.hasScrollBar = false;
        this.entries.spacing = this.style().geo.rowGap;
        this.rows();
    }

    public WView rows() {
        if (this.rowsCell != null) {
            this.remove(this.rowsCell);
        }

        this.rowsCell = this.add(this.theme.view()).expandX().top();
        this.rows = (WView)this.rowsCell.widget();
        this.rows.spacing = this.style().geo.rowGap;
        return this.rows;
    }

    public void heading(String heading, WRailCategory counted, String tally) {
        this.heading = heading;
        this.counted = counted;
        this.tally = tally;
        this.invalidate();
    }

    public void mark(WRailCategory entry) {
        this.entries.selected = entry;

        for (Cell<?> cell : this.entries.cells) {
            if (cell.widget() instanceof WRailCategory category) {
                category.marked = category == entry;
            }
        }
    }

    public void calculateSize() {
        BepGuiTheme theme = this.theme();
        Session session = theme.session;
        this.search.calculateSize();
        RailLayout.arrange(
            Utils.getWindowWidth(),
            Utils.getWindowHeight(),
            session.insetLeft,
            session.insetTop,
            session.insetRight,
            session.insetBottom + this.screen.helpHeight(),
            theme.scale(1.0),
            theme.hairline(),
            this.search.height,
            this.layout
        );
        this.entries.maxHeight = this.layout.entriesH;
        this.rows.maxHeight = this.layout.rowsH;
        super.calculateSize();
    }

    protected void onCalculateSize() {
        BepGuiTheme theme = this.theme();
        this.width = this.layout.w;
        this.height = this.layout.h;
        this.shownHeading = TextFit.cut(this.heading, this.layout.stripW - 2.0 * theme.scale(12.0), text -> theme.textWidth(text, text.length(), true));
        this.headingWidth = theme.textWidth(this.shownHeading, this.shownHeading.length(), true);
        this.measuredCount = null;
    }

    protected void onCalculateWidgetPositions() {
        this.x = this.layout.x;
        this.y = this.layout.y;
        place(this.searchCell, this.layout.fieldX, this.layout.fieldY, this.layout.fieldW, this.layout.fieldH);
        place(this.entriesCell, this.layout.entriesX, this.layout.entriesY, this.layout.entriesW, this.layout.entriesH);
        place(this.rowsCell, this.layout.rowsX, this.layout.rowsY, this.layout.rowsW, this.layout.rowsH);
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
            Motion m = theme.motion;
            theme.backdrop(renderer);
            if (this.intro.kind < 0) {
                Session session = theme.session;
                this.intro.arm(m, st.motion, session.pageTime, session.pageFrame, session.pageFull, true, this.staggerAt(this.x, this.y), 0);
            }

            double blur = theme.scale(st.geo.shadowBlur);
            double drop = theme.scale(st.geo.shadowDrop);
            double reach = blur + drop;
            boolean layer = BepLayer.begin(
                renderer, theme, this.x - reach, this.y - reach, this.width + 2.0 * reach, this.height + 2.0 * reach, this.intro.alpha(m, st.motion)
            );
            BepPaint.windowShadow(
                this.sink(renderer),
                st,
                theme.tones,
                this.x,
                this.y,
                this.width,
                this.height,
                theme.windowRadius(),
                blur,
                drop,
                1.0,
                (Boolean)theme.windowShadow.get()
            );
            boolean hidden = super.render(renderer, mouseX, mouseY, delta);
            if (layer) {
                BepLayer.end(renderer, theme);
            }

            return hidden;
        }
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        Tones t = theme.tones;
        BepRender.QuadSink s = this.sink(renderer);
        double radius = theme.windowRadius();
        double line = theme.hairline();
        BepPaint.frame(s, t, this.x, this.y, this.width, this.height, radius, line);
        BepPaint.well(s, t, this.x + line, this.y + line, this.layout.columnW - line, this.height - 2.0 * line, Math.max(0.0, radius - line), 5);
        BepPaint.rule(s, t, this.layout.ruleX, this.y + line, this.layout.ruleW, this.height - 2.0 * line);
        double titleH = theme.textHeight(true);
        double tx = this.layout.stripX + theme.scale(12.0);
        double ty = this.layout.stripY + BepRender.snap((this.layout.stripH - titleH) / 2.0);
        renderer.text(this.shownHeading, tx, ty, t.title, true);
        String count = this.counted != null ? this.counted.tally() : this.tally;
        if (count != null && !count.isEmpty()) {
            if (count != this.measuredCount) {
                this.measuredCount = count;
                this.countWidth = theme.textWidth(count);
            }

            double cx = tx + this.headingWidth + theme.scale(8.0);
            if (cx + this.countWidth <= this.layout.stripX + this.layout.stripW - theme.scale(12.0)) {
                renderer.text(count, cx, ty + titleH - theme.textHeight(), t.textDim, false);
            }
        }
    }

    public static final class WEntries extends WBepView {
        WRailCategory selected;
        private final Glide glide = new Glide();

        public WEntries() {
        }

        @Override
        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            if (this.selected != null && this.selected.parent == this && !this.cells.isEmpty()) {
                BepGuiTheme theme = this.theme();
                MotionSpec spec = theme.style.motion;
                WWidget first = ((Cell)this.cells.getFirst()).widget();
                double from = this.selected.y - first.y;
                this.glide.to(from, from + this.selected.height, theme.motion.moveDt(), spec.glideLead, spec.glideTrail, spec.glideZeta);
                BepPaint.selection(
                    this.sink(renderer),
                    theme.tones,
                    this.selected.x,
                    first.y + this.glide.a(),
                    this.selected.width,
                    this.glide.b() - this.glide.a(),
                    theme.smallRadius(),
                    theme.scale(1.0),
                    1.0
                );
            }

            super.onRender(renderer, mouseX, mouseY, delta);
        }
    }
}
