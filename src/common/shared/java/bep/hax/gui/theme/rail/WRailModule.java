package bep.hax.gui.theme.rail;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepLayer;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.Session;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Knob;
import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.layout.TextFit;
import bep.hax.gui.theme.style.BepStyle;
import bep.hax.gui.theme.style.MotionSpec;
import bep.hax.gui.theme.style.Tones;
import bep.hax.gui.theme.widgets.WBepModuleBase;
import bep.hax.util.Lang;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WRailModule extends WBepModuleBase {
    private static final double SIDE = 12.0;
    private final boolean described;
    private final int order;
    private final Knob knob;
    private final Color ink = new Color();
    private String description;
    private String shownTitle;
    private String shownDescription;
    private double titleWidth;
    private double toggleWidth;
    private boolean showHint;

    public WRailModule(Module module, String title, boolean described, int order) {
        super(module, title);
        this.described = described;
        this.order = order;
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
        this.width = side + this.titleWidth + side + this.toggleWidth + side;
        if (this.hint != null) {
            this.width = this.width + (this.hintWidth + side);
        }

        this.width = Math.ceil(this.width);
        this.height = pad + textH + pad;
        if (this.description != null) {
            this.height += textH;
        }
    }

    protected void onCalculateWidgetPositions() {
        BepGuiTheme theme = this.theme();
        double side = theme.scale(12.0);
        double room = this.width - side - side - this.toggleWidth - side;
        this.showHint = this.hint != null && this.titleWidth + side + this.hintWidth <= room;
        this.shownTitle = TextFit.cut(this.title, this.showHint ? room - side - this.hintWidth : room, theme::textWidth);
        this.shownDescription = this.description == null ? null : TextFit.cut(this.description, room, theme::textWidth);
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
                this.intro.arm(m, spec, session.listTime, session.listFrame, true, false, this.staggerAt(this.x, this.y), this.order);
            } else {
                this.intro.arm(m, spec, session.pageTime, session.pageFrame, session.pageFull, false, this.staggerAt(this.x, this.y), this.order);
            }
        }

        double alpha = this.intro.alpha(m, spec);
        if (!(alpha <= 0.0)) {
            double left = this.x - BepRender.snap(theme.scale(spec.slideUnits) * this.intro.travel(m, spec));
            boolean layer = BepLayer.begin(renderer, theme, left, this.y, this.width, this.height, alpha);
            double side = theme.scale(12.0);
            double textH = theme.textHeight();
            double ty = this.y + theme.scale(st.geo.rowPad);
            double on = Ease.apply(spec.activeCurve, this.active);
            BepRender.QuadSink s = this.sink(renderer);
            BepPaint.row(s, st, t, left, this.y, this.width, this.height, theme.smallRadius(), this.touch.hover, this.touch.press, on, left, this.width);
            BepColor.mix(this.ink, t.textOff, t.text, this.touch.hover);
            BepColor.mix(this.ink, this.ink, t.title, on);
            renderer.text(this.shownTitle, left + side, ty, this.ink, false);
            if (this.shownDescription != null) {
                renderer.text(this.shownDescription, left + side, ty + textH, t.textDim, false);
            }

            double toggleX = BepRender.snap(left + this.width - side - this.toggleWidth);
            if (this.showHint) {
                renderer.text(this.hint, toggleX - side - this.hintWidth, ty, t.textDim, false);
            }

            double trackH = BepRender.snap(textH);
            BepPaint.toggle(
                s,
                st,
                t,
                toggleX,
                this.y + BepRender.snap((this.height - trackH) / 2.0),
                this.toggleWidth,
                trackH,
                this.knob.on,
                this.knob.place,
                this.touch,
                theme.hairline()
            );
            if (layer) {
                BepLayer.end(renderer, theme);
            }
        }
    }
}
