package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepPlatform;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.Session;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Glide;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.layout.TabBarLayout;
import bep.hax.gui.theme.style.BepStyle;
import bep.hax.gui.theme.style.Geometry;
import bep.hax.gui.theme.style.MotionSpec;
import bep.hax.gui.theme.style.Tones;
import bep.hax.util.Lang;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.tabs.Tab;
import meteordevelopment.meteorclient.gui.tabs.TabScreen;
import meteordevelopment.meteorclient.gui.tabs.Tabs;
import meteordevelopment.meteorclient.gui.utils.Cell;
import meteordevelopment.meteorclient.gui.widgets.WTopBar;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WBepTopBar extends WTopBar implements BepWidget {
    private final TabBarLayout.Result layout = new TabBarLayout.Result();
    private final List<WBepTopBar.WBepTab> tabs = new ArrayList<>();
    private final List<Cell<WBepTopBar.WBepTab>> tabCells = new ArrayList<>();
    private double[] widths = new double[0];
    private WBepBrand brand;
    private Cell<WBepBrand> brandCell;
    private double markFrom;
    private double markTo;
    private double markAcross = Double.NaN;
    private double reach = 1.0;

    public WBepTopBar() {
    }

    public void init() {
        BepGuiTheme theme = this.theme();
        Session session = theme.session;
        if (session.pageFull) {
            session.tabGlide.reset();
            this.reach = 0.0;
        }

        if (theme.style.geo.barBrand) {
            this.brand = new WBepBrand();
            this.brandCell = this.add(this.brand);
        }

        for (Tab tab : Tabs.get()) {
            WBepTopBar.WBepTab button = new WBepTopBar.WBepTab(tab);
            this.tabs.add(button);
            this.tabCells.add(this.add(button).expandWidgetX().expandWidgetY());
        }
    }

    protected Color getButtonColor(boolean pressed, boolean hovered) {
        return this.tones().control;
    }

    protected Color getNameColor() {
        return this.tones().text;
    }

    private boolean vertical() {
        return this.style().geo.tabAnchor == Geometry.TabAnchor.Left;
    }

    protected void onCalculateSize() {
        BepGuiTheme theme = this.theme();
        Geometry g = theme.style.geo;
        Session session = theme.session;
        int count = this.tabs.size();
        if (this.widths.length != count) {
            this.widths = new double[count];
        }

        double itemH = 0.0;

        for (int i = 0; i < count; i++) {
            this.widths[i] = this.tabs.get(i).width;
            itemH = Math.max(itemH, this.tabs.get(i).height);
        }

        double brandW = this.brand != null ? this.brand.width : 0.0;
        double brandH = this.brand != null ? this.brand.height : 0.0;
        TabBarLayout.arrange(
            g.tabAnchor,
            g.tabFill,
            Utils.getWindowWidth(),
            Utils.getWindowHeight(),
            theme.scale(1.0),
            BepRender.snap(theme.scale(g.tabPad)),
            BepRender.snap(theme.scale(g.tabGap)),
            BepRender.snap(theme.scale(g.tabMargin)),
            this.widths,
            itemH,
            theme.textHeight(),
            brandW,
            brandH,
            g.brandTrailing,
            this.layout
        );
        this.width = this.layout.w;
        this.height = this.layout.h;
        session.barThickness = this.layout.thickness;
        session.insetLeft = this.layout.insetLeft;
        session.insetTop = this.layout.insetTop;
        session.insetRight = this.layout.insetRight;
        session.insetBottom = this.layout.insetBottom;
        if (session.tabCount != count) {
            session.tabGlide.reset();
            session.tabCount = count;
        }

        if (this.brand != null) {
            this.brand.visible = this.layout.brand;
        }
    }

    protected void onCalculateWidgetPositions() {
        this.x = this.layout.x;
        this.y = this.layout.y;

        for (int i = 0; i < this.tabCells.size(); i++) {
            Cell<WBepTopBar.WBepTab> cell = this.tabCells.get(i);
            cell.x = Math.round(this.layout.itemX[i]);
            cell.y = Math.round(this.layout.itemY[i]);
            cell.width = this.layout.itemW[i];
            cell.height = this.layout.itemH;
            cell.alignWidget();
        }

        if (this.brandCell != null) {
            this.brandCell.x = Math.round(this.layout.brandX);
            this.brandCell.y = Math.round(this.layout.brandY);
            this.brandCell.width = this.brand.width;
            this.brandCell.height = this.brand.height;
            this.brandCell.alignWidget();
        }
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepStyle st = theme.style;
        MotionSpec spec = st.motion;
        Tones t = theme.tones;
        BepRender.QuadSink s = this.sink(renderer);
        theme.backdrop(renderer);
        BepPaint.tabBar(s, st, t, this.x, this.y, this.width, this.height, theme.radius(), theme.hairline());
        WBepTopBar.WBepTab open = null;

        for (int i = 0; i < this.tabs.size() && open == null; i++) {
            if (this.tabs.get(i).open()) {
                open = this.tabs.get(i);
            }
        }

        this.markAcross = Double.NaN;
        if (open != null) {
            boolean vertical = this.vertical();
            Glide glide = theme.session.tabGlide;
            double origin = vertical ? this.y : this.x;
            double from = (vertical ? open.y : open.x) - origin;
            if (!vertical && this.layout.rows > 1) {
                glide.reset();
            }

            glide.to(from, from + (vertical ? open.height : open.width), theme.motion.moveDt(), spec.glideLead, spec.glideTrail, spec.glideZeta);
            this.markFrom = origin + glide.a();
            this.markTo = origin + glide.b();
            this.markAcross = vertical ? open.x : open.y;
            this.reach = Ease.ramp(this.reach, 1.0, theme.motion.moveDt(), spec.lineSeconds);
            double drawn = Ease.apply(spec.lineCurve, this.reach);
            if (vertical) {
                BepPaint.tabIndicator(s, st, t, open.x, this.markFrom, open.width, this.markTo - this.markFrom, theme.smallRadius(), theme.scale(1.0), drawn);
            } else {
                BepPaint.tabIndicator(s, st, t, this.markFrom, open.y, this.markTo - this.markFrom, open.height, theme.smallRadius(), theme.scale(1.0), drawn);
            }
        }
    }

    private class WBepTab extends WTopBarButton implements BepWidget {
        private final Tab tab;
        private final Touch touch = new Touch();
        private final Color ink = new Color();
        private String label;

        public WBepTab(Tab tab) {
            super(tab);
            this.tab = tab;
        }

        boolean open() {
            return BepPlatform.screen() instanceof TabScreen screen && screen.tab == this.tab;
        }

        private double covered() {
            if (Double.isNaN(WBepTopBar.this.markAcross)) {
                return 0.0;
            } else {
                boolean vertical = WBepTopBar.this.vertical();
                if ((vertical ? this.x : this.y) != WBepTopBar.this.markAcross) {
                    return 0.0;
                } else {
                    double start = vertical ? this.y : this.x;
                    double length = vertical ? this.height : this.width;
                    if (length <= 0.0) {
                        return 0.0;
                    } else {
                        double overlap = Math.min(WBepTopBar.this.markTo, start + length) - Math.max(WBepTopBar.this.markFrom, start);
                        return overlap > 0.0 ? Math.min(overlap / length, 1.0) : 0.0;
                    }
                }
            }
        }

        private double inset() {
            return this.pad() + this.theme.scale(this.style().geo.tabIndent);
        }

        protected void onCalculateSize() {
            double pad = this.pad();
            this.label = Lang.ui(this.tab.name);
            this.width = this.inset() + this.theme.textWidth(this.label) + this.inset();
            this.height = pad + this.theme.textHeight() + pad;
        }

        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            BepGuiTheme theme = this.theme();
            BepStyle st = theme.style;
            double selected = this.covered();
            this.touch.step(theme.motion, st.motion, this.hot(this.mouseOver), this.pressed, false);
            BepPaint.tabHover(
                this.sink(renderer),
                st,
                theme.tones,
                this.x,
                this.y,
                this.width,
                this.height,
                theme.smallRadius(),
                theme.scale(1.0),
                this.touch.hover * (1.0 - selected)
            );
            renderer.text(
                this.label,
                this.x + this.inset(),
                this.y + BepRender.snap((this.height - theme.textHeight()) / 2.0),
                BepPaint.tabInk(this.ink, st, theme.tones, this.touch.hover, selected),
                false
            );
        }
    }
}
