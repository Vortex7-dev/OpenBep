package bep.hax.gui.theme.command;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepPlatform;
import bep.hax.gui.theme.BepRender;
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
import net.minecraft.world.item.ItemStack;

public class WCommandRow extends WBepModuleBase {
    private static final double SIDE = 12.0;
    private static final double ICON = 20.0;
    private static final double GAP = 8.0;
    private final WCommandList list;
    private final int index;
    private final int from;
    private final int to;
    private final ItemStack icon;
    private final Knob knob;
    private final Color ink = new Color();
    private final Runnable iconTask = this::drawIcon;
    private GuiRenderer renderer;
    private double iconX;
    private double iconY;
    private String category;
    private double titleWidth;
    private double categoryWidth;
    private double toggleWidth;
    private String shown = "";
    private int shownFrom;
    private int shownTo;
    private String head = "";
    private String mark = "";
    private String tail = "";
    private double markX;
    private double tailX;
    private boolean showCategory;
    private boolean showHint;
    private double lit = -1.0;

    public WCommandRow(WCommandList list, int index, Module module, String title, int from, int to) {
        super(module, title);
        this.list = list;
        this.index = index;
        this.from = Math.max(0, Math.min(from, title.length()));
        this.to = Math.max(this.from, Math.min(to, title.length()));
        this.icon = BepPlatform.icon(module.category);
        this.knob = new Knob(module.isActive());
    }

    @Override
    public void onMouseMoved(double mouseX, double mouseY, double lastMouseX, double lastMouseY) {
        super.onMouseMoved(mouseX, mouseY, lastMouseX, lastMouseY);
        if (this.mouseOver && (mouseX != lastMouseX || mouseY != lastMouseY)) {
            this.list.point(this.index);
        }
    }

    private double iconSpace() {
        return this.theme().categoryIcons() ? this.theme.scale(28.0) : 0.0;
    }

    protected void onCalculateSize() {
        BepGuiTheme theme = this.theme();
        double side = theme.scale(12.0);
        double gap = theme.scale(8.0);
        this.measureHint();
        this.category = Lang.ui(this.module.category.name);
        this.titleWidth = theme.textWidth(this.title);
        this.categoryWidth = theme.textWidth(this.category);
        this.toggleWidth = Math.round(theme.textHeight() * BepPaint.toggleAspect(theme.style));
        this.width = side + this.iconSpace() + this.titleWidth + gap + this.categoryWidth + gap + this.toggleWidth + side;
        if (this.hint != null) {
            this.width = this.width + (this.hintWidth + gap);
        }

        this.width = Math.ceil(this.width);
        this.height = this.list.rowHeight();
    }

    protected void onCalculateWidgetPositions() {
        BepGuiTheme theme = this.theme();
        double gap = theme.scale(8.0);
        double room = this.width - theme.scale(12.0) - this.iconSpace() - gap - this.toggleWidth - theme.scale(12.0);
        this.showHint = this.hint != null && this.titleWidth + gap + this.hintWidth <= room;
        double titleRoom = this.showHint ? room - gap - this.hintWidth : room;
        this.showCategory = this.titleWidth + gap + this.categoryWidth <= titleRoom;
        this.shown = TextFit.cut(this.title, titleRoom, theme::textWidth);
        int kept = this.shown.equals(this.title) ? this.title.length() : Math.max(0, this.shown.length() - 2);
        this.shownFrom = Math.min(this.from, kept);
        this.shownTo = Math.min(this.to, kept);
        this.head = this.shown.substring(0, this.shownFrom);
        this.mark = this.shown.substring(this.shownFrom, this.shownTo);
        this.tail = this.shown.substring(this.shownTo);
        this.markX = theme.textWidth(this.shown, this.shownFrom, false);
        this.tailX = theme.textWidth(this.shown, this.shownTo, false);
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepStyle st = theme.style;
        MotionSpec spec = st.motion;
        Motion m = theme.motion;
        Tones t = theme.tones;
        this.stepState();
        this.knob.step(m, spec, this.module.isActive());
        boolean selected = this.list.selected(this.index);
        this.lit = this.lit < 0.0 ? (selected ? 1 : 0) : Ease.approach(this.lit, selected ? 1.0 : 0.0, m.fadeDt(), selected ? spec.hoverTau : spec.hoverOutTau);
        double side = theme.scale(12.0);
        double gap = theme.scale(8.0);
        double textH = theme.textHeight();
        double ty = this.y + BepRender.snap((this.height - textH) / 2.0);
        double on = Ease.apply(spec.activeCurve, this.active);
        BepRender.QuadSink s = this.sink(renderer);
        BepPaint.row(s, st, t, this.x, this.y, this.width, this.height, theme.smallRadius(), 0.0, this.touch.press, on, this.x, this.width);
        double left = this.x + side;
        if (theme.categoryIcons()) {
            double size = theme.scale(20.0);
            this.iconX = left;
            this.iconY = this.y + BepRender.snap((this.height - size) / 2.0);
            this.renderer = renderer;
            renderer.post(this.iconTask);
            left += size + gap;
        }

        BepColor.mix(this.ink, t.textOff, t.text, this.lit);
        BepColor.mix(this.ink, this.ink, t.title, on);
        if (!this.head.isEmpty()) {
            renderer.text(this.head, left, ty, this.ink, false);
        }

        if (!this.mark.isEmpty()) {
            renderer.text(this.mark, left + this.markX, ty, t.accent2, false);
        }

        if (!this.tail.isEmpty()) {
            renderer.text(this.tail, left + this.tailX, ty, this.ink, false);
        }

        if (this.showCategory) {
            renderer.text(this.category, left + this.titleWidth + gap, ty, t.textDim, false);
        }

        double toggleX = BepRender.snap(this.x + this.width - side - this.toggleWidth);
        if (this.showHint) {
            renderer.text(this.hint, toggleX - gap - this.hintWidth, ty, t.textDim, false);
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
    }

    private void drawIcon() {
        this.renderer.item(this.icon, (int)this.iconX, (int)this.iconY, (float)this.theme.scale(1.25), false);
    }
}
