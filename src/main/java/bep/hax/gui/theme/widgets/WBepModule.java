package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.Session;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.anim.Wash;
import bep.hax.gui.theme.layout.TextFit;
import bep.hax.gui.theme.style.BepStyle;
import bep.hax.gui.theme.style.MotionSpec;
import bep.hax.gui.theme.style.Tones;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.utils.AlignmentX;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WBepModule extends WBepModuleBase {
    private static final double[] SPAN = new double[2];
    private final Color ink = new Color();
    private final Color hintInk = new Color();
    private double titleWidth;
    private String shownTitle;
    private double shownWidth;

    public WBepModule(Module module, String title) {
        super(module, title);
    }

    public double pad() {
        return this.theme.scale(this.style().geo.rowPad);
    }

    private boolean showBar() {
        return this.theme().activeIndicator.get() != BepGuiTheme.ActiveIndicator.Dot;
    }

    private boolean showDot() {
        return this.theme().activeIndicator.get() != BepGuiTheme.ActiveIndicator.Bar;
    }

    private double gutter() {
        return this.showBar() ? this.theme.scale(this.style().geo.barWidth + 1.0) : 0.0;
    }

    private double dotSize() {
        return this.theme.scale(this.style().geo.dotSize);
    }

    protected void onCalculateSize() {
        double pad = this.pad();
        this.titleWidth = this.theme.textWidth(this.title);
        this.shownTitle = this.title;
        this.shownWidth = this.titleWidth;
        this.measureHint();
        this.width = pad + this.gutter() + this.titleWidth + pad;
        if (this.hint != null) {
            this.width = this.width + (this.hintWidth + pad);
        }

        if (this.showDot()) {
            this.width = this.width + (this.dotSize() + pad);
        }

        this.width = Math.ceil(this.width);
        this.height = pad + this.theme.textHeight() + pad;
    }

    protected void onCalculateWidgetPositions() {
        double pad = this.pad();
        double room = this.width - pad - this.gutter() - pad - (this.showDot() ? this.dotSize() + pad : 0.0);
        if (room >= this.titleWidth) {
            this.shownTitle = this.title;
            this.shownWidth = this.titleWidth;
        } else {
            this.shownTitle = TextFit.cut(this.title, room, this.theme::textWidth);
            this.shownWidth = this.theme.textWidth(this.shownTitle);
        }
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepStyle st = theme.style;
        MotionSpec spec = st.motion;
        Motion m = theme.motion;
        Tones t = theme.tones;
        this.stepState();
        if (this.intro.kind < 0) {
            Session session = theme.session;
            int row = this.parent != null && !(this.height <= 0.0) ? (int)Math.max(0L, Math.round((this.y - this.parent.y) / this.height)) : 0;
            this.intro.arm(m, spec, session.pageTime, session.pageFrame, session.pageFull, false, this.staggerAt(this.x, this.y), row);
        }

        double alpha = this.intro.alpha(m, spec);
        double top = this.y + BepRender.snap(theme.scale(spec.riseUnits) * this.intro.travel(m, spec));
        double pad = this.pad();
        double on = Ease.apply(spec.activeCurve, this.active);
        double washLeft = this.x;
        double washWidth = this.width;
        double tint = on;
        if (this.wash < 1.0) {
            Wash.span(this.x, this.width, this.washOrigin, Ease.apply(spec.activeCurve, this.wash), SPAN);
            washLeft = SPAN[0];
            washWidth = SPAN[1];
            tint = 1.0;
        }

        BepRender.QuadSink s = this.sink(renderer);
        BepPaint.row(s, st, t, this.x, top, this.width, this.height, theme.smallRadius(), this.touch.hover, this.touch.press, tint, washLeft, washWidth);
        double left = this.x + pad + this.gutter();
        double right = this.x + this.width - pad;
        double dotX = right;
        boolean marker = this.showDot();
        if (marker) {
            right -= this.dotSize();
            dotX = right;
            right -= pad;
        }

        BepPaint.indicator(s, st, t, this.x, top, this.width, this.height, theme.scale(1.0), on, this.showBar(), marker, dotX);
        if (this.hint != null && right - this.hintWidth >= left + this.titleWidth + pad) {
            right -= this.hintWidth;
            renderer.text(this.hint, right, top + pad, BepColor.fade(this.hintInk, t.textDim, alpha), false);
            right -= pad;
        }

        double tx = left;
        double available = right - left;
        if (theme.moduleAlignment.get() == AlignmentX.Center) {
            tx = left + (available / 2.0 - this.shownWidth / 2.0);
        } else if (theme.moduleAlignment.get() == AlignmentX.Right) {
            tx = left + (available - this.shownWidth);
        }

        BepColor.mix(this.ink, t.textOff, t.text, this.touch.hover);
        BepColor.mix(this.ink, this.ink, t.title, on);
        renderer.text(this.shownTitle, tx, top + pad, BepColor.fade(this.ink, this.ink, alpha), false);
    }
}
