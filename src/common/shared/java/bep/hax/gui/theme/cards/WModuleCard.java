package bep.hax.gui.theme.cards;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepLayer;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.Session;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Knob;
import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.anim.Wash;
import bep.hax.gui.theme.layout.TextFit;
import bep.hax.gui.theme.style.BepStyle;
import bep.hax.gui.theme.style.MotionSpec;
import bep.hax.gui.theme.style.Tones;
import bep.hax.gui.theme.widgets.WBepModuleBase;
import bep.hax.util.Lang;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WModuleCard extends WBepModuleBase {
    private static final double SIDE = 12.0;
    private static final double GAP = 8.0;
    private static final double LINE_GAP = 4.0;
    private static final double STAR = 10.0;
    private static final double[] SPAN = new double[2];
    private final boolean described;
    private final Knob knob;
    private final Color ink = new Color();
    private String description;
    private String shownTitle;
    private String shownDescription;
    private double titleWidth;
    private double shownTitleWidth;
    private double toggleWidth;
    private boolean showHint;
    private boolean starred;

    public WModuleCard(Module module, String title, boolean described) {
        super(module, title);
        this.described = described;
        this.knob = new Knob(module.isActive());
    }

    protected void onCalculateSize() {
        BepGuiTheme theme = this.theme();
        double side = theme.scale(12.0);
        double pad = theme.scale(theme.style.geo.rowPad);
        double textH = theme.textHeight();
        this.measureHint();
        this.titleWidth = theme.textWidth(this.title);
        this.toggleWidth = Math.round(textH * BepPaint.toggleAspect(theme.style));
        this.description = this.described && this.module.description != null && !this.module.description.isEmpty() ? Lang.tr(this.module.description) : null;
        this.width = Math.ceil(side + this.titleWidth + side + this.toggleWidth + side);
        this.height = pad + textH + pad;
        if (this.described) {
            this.height = this.height + (theme.scale(4.0) + textH);
        }
    }

    protected void onCalculateWidgetPositions() {
        BepGuiTheme theme = this.theme();
        double side = theme.scale(12.0);
        double gap = theme.scale(8.0);
        double star = theme.scale(10.0);
        this.starred = this.module.favorite;
        double room = this.width - side - side - this.toggleWidth - side;
        double descriptionRoom = this.width - side - side;
        if (this.starred) {
            if (this.described) {
                descriptionRoom -= star + gap;
            } else {
                room -= star + gap;
            }
        }

        this.showHint = this.hint != null && this.titleWidth + gap + this.hintWidth <= room;
        this.shownTitle = TextFit.cut(this.title, this.showHint ? room - gap - this.hintWidth : room, theme::textWidth);
        this.shownTitleWidth = theme.textWidth(this.shownTitle);
        this.shownDescription = this.description == null ? null : TextFit.cut(this.description, descriptionRoom, theme::textWidth);
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepStyle st = theme.style;
        MotionSpec spec = st.motion;
        Motion m = theme.motion;
        Tones t = theme.tones;
        this.stepState();
        this.knob.step(m, spec, this.module.isActive());
        if (this.intro.kind < 0) {
            Session session = theme.session;
            if (session.listFrame > session.pageFrame) {
                this.intro.arm(m, spec, session.listTime, session.listFrame, true, false, this.staggerAt(this.x, this.y), 0);
            } else {
                this.intro.arm(m, spec, session.pageTime, session.pageFrame, session.pageFull, false, this.staggerAt(this.x, this.y), 0);
            }
        }

        double alpha = this.intro.alpha(m, spec);
        if (!(alpha <= 0.0)) {
            double top = this.y + BepRender.snap(theme.scale(spec.riseUnits) * this.intro.travel(m, spec));
            boolean layer = BepLayer.begin(renderer, theme, this.x, top, this.width, this.height, alpha);
            double side = theme.scale(12.0);
            double gap = theme.scale(8.0);
            double textH = theme.textHeight();
            double ty = top + theme.scale(st.geo.rowPad);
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
            BepPaint.card(
                s,
                t,
                this.x,
                top,
                this.width,
                this.height,
                theme.smallRadius(),
                theme.hairline(),
                this.touch.hover,
                this.touch.press,
                tint,
                washLeft,
                washWidth
            );
            BepColor.mix(this.ink, t.textOff, t.text, this.touch.hover);
            BepColor.mix(this.ink, this.ink, t.title, on);
            renderer.text(this.shownTitle, this.x + side, ty, this.ink, false);
            if (this.showHint) {
                renderer.text(this.hint, this.x + side + this.shownTitleWidth + gap, ty, t.textDim, false);
            }

            double descriptionY = ty + textH + theme.scale(4.0);
            if (this.shownDescription != null) {
                renderer.text(this.shownDescription, this.x + side, descriptionY, t.textDim, false);
            }

            double toggleX = BepRender.snap(this.x + this.width - side - this.toggleWidth);
            double trackH = BepRender.snap(textH);
            BepPaint.toggle(s, st, t, toggleX, ty, this.toggleWidth, trackH, this.knob.on, this.knob.place, this.touch, theme.hairline());
            if (this.starred) {
                double size = BepRender.snap(theme.scale(10.0));
                double sx = this.described ? this.x + this.width - side - size : toggleX - gap - size;
                double sy = (this.described ? descriptionY : ty) + BepRender.snap((textH - size) / 2.0);
                renderer.quad(sx, sy, size, size, GuiRenderer.FAVORITE_YES, t.favorite);
            }

            if (layer) {
                BepLayer.end(renderer, theme);
            }
        }
    }
}
