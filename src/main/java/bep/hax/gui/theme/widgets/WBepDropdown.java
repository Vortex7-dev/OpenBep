package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepPlatform;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Expand;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.style.BepStyle;
import bep.hax.gui.theme.style.MotionSpec;
import bep.hax.gui.theme.style.Tones;
import bep.hax.util.Lang;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.input.WDropdown;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WBepDropdown<T> extends WDropdown<T> implements BepWidget {
    private final Touch touch = new Touch();
    private final Expand expand = new Expand();
    private double eased;

    public WBepDropdown(T[] values, T value) {
        super(values, value);
    }

    protected WDropdownRoot createRootWidget() {
        return new WBepDropdown.WRoot();
    }

    protected WDropdown<T>.WDropdownValue createValueWidget() {
        return new WBepDropdown.WValue();
    }

    public boolean render(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        MotionSpec spec = this.style().motion;
        if (spec.expandSeconds > 0.0) {
            this.expand.step(this.expanded, this.motion().moveDt(), spec.expandSeconds);
            this.eased = Ease.apply(spec.expandCurve, this.expand.p);
            this.animProgress = Expand.drive(this.eased, this.expanded, delta);
        } else {
            this.eased = this.animProgress;
        }

        return super.render(renderer, mouseX, mouseY, delta);
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepStyle st = theme.style;
        Tones t = theme.tones;
        double pad = this.pad();
        double s = theme.textHeight();
        this.touch.step(theme.motion, st.motion, this.hot(this.mouseOver), this.pressed, this.expanded);
        BepPaint.control(
            this.sink(renderer), st, t, this.x, this.y, this.width, this.height, theme.radius(), theme.hairline(), this.touch, this.eased > 0.0 ? 3 : 15
        );
        renderer.text(Lang.value(this.get()), this.x + pad, this.y + pad, t.text, false);
        renderer.rotatedQuad(this.x + pad + this.maxValueWidth + pad, this.y + pad, s, s, this.eased * 180.0, GuiRenderer.TRIANGLE, t.textDim);
    }

    private static class WRoot extends WDropdownRoot implements BepWidget {
        private boolean layered;

        private WRoot() {
        }

        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            BepGuiTheme theme = this.theme();
            this.layered = BepPlatform.textDeferred() && BepPlatform.vanillaFont(theme) && BepPlatform.deferredFill(renderer, this, theme.tones.popup);
            if (!this.layered) {
                double line = theme.hairline();
                BepPaint.popup(this.sink(renderer), theme.tones, this.x, this.y - line, this.width, this.height + line, theme.radius(), line, 12);
            }
        }
    }

    private class WValue extends WDropdown<T>.WDropdownValue implements BepWidget {
        private final Touch touch = new Touch();
        private final Color plate = new Color();

        private WValue() {
            super();
        }

        protected void onCalculateSize() {
            double pad = this.pad();
            this.width = pad + this.theme.textWidth(Lang.value(this.value)) + pad;
            this.height = pad + this.theme.textHeight() + pad;
        }

        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            BepGuiTheme theme = this.theme();
            BepStyle st = theme.style;
            Tones t = theme.tones;
            BepRender.QuadSink s = this.sink(renderer);
            boolean current = this.value.equals(WBepDropdown.this.get());
            this.touch.step(theme.motion, st.motion, this.mouseOver, this.pressed, false);
            if (((WBepDropdown.WRoot)WBepDropdown.this.root).layered) {
                if (this.touch.hover > 0.0) {
                    BepPlatform.deferredFill(renderer, this, BepColor.fade(this.plate, t.rowHover, this.touch.hover));
                }
            } else {
                BepPaint.row(
                    s, st, t, this.x, this.y, this.width, this.height, theme.smallRadius(), this.touch.hover, this.touch.press, 0.0, this.x, this.width
                );
                if (current) {
                    BepPaint.indicator(s, st, t, this.x, this.y, this.width, this.height, theme.scale(1.0), 1.0, true, false, 0.0);
                }
            }

            renderer.text(Lang.value(this.value), this.x + this.pad(), this.y + this.pad(), current ? t.accent : t.text, false);
        }
    }
}
