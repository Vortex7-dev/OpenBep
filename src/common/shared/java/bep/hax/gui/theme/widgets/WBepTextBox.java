package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepPlatform;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.style.Tones;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.utils.CharFilter;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox.ICompletionItem;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox.Renderer;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WBepTextBox extends WTextBox implements BepWidget {
    private static final double BLINK = 0.57;
    private static final double CARET_FADE = 0.1;
    private final Touch touch = new Touch();
    private final Color caretInk = new Color();
    private boolean caretOn;
    private double blinkTimer;
    private double caret;
    private long completionsFrame = Long.MIN_VALUE;

    public WBepTextBox(String text, String placeholder, CharFilter filter, Class<? extends Renderer> renderer) {
        super(text, placeholder, filter, renderer);
    }

    protected WContainer createCompletionsRootWidget() {
        return new WBepTextBox.WCompletions();
    }

    protected <T extends WWidget & ICompletionItem> T createCompletionsValueWidth(String completion, boolean selected) {
        return (T)(new WBepTextBox.CompletionItem(completion, selected));
    }

    protected void onCursorChanged() {
        this.caretOn = true;
        this.blinkTimer = 0.0;
        this.caret = this.focused ? 1.0 : 0.0;
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        Motion m = theme.motion;
        Tones t = theme.tones;
        BepRender.QuadSink s = this.sink(renderer);
        this.touch.step(m, theme.style.motion, this.hot(this.mouseOver), false, this.focused);
        this.blinkTimer = this.blinkTimer + m.wallDt();
        if (this.blinkTimer >= 0.57) {
            this.caretOn = !this.caretOn;
            this.blinkTimer = 0.0;
        }

        this.caret = Ease.ramp(this.caret, this.focused && this.caretOn ? 1.0 : 0.0, m.wallDt(), 0.1);
        boolean listed = this.focused && this.completionsFrame >= m.frameId() - 1L;
        BepPaint.control(s, theme.style, t, this.x, this.y, this.width, this.height, theme.radius(), theme.hairline(), this.touch, listed ? 3 : 15);
        double pad = this.pad();
        double overflowWidth = this.getOverflowWidthForRender();
        renderer.scissorStart(this.x + pad, this.y + pad, this.width - pad * 2.0, this.height - pad * 2.0);
        if (!this.text.isEmpty()) {
            this.renderer.render(renderer, this.x + pad - overflowWidth, this.y + pad, this.text, t.text);
        } else if (this.placeholder != null) {
            this.renderer.render(renderer, this.x + pad - overflowWidth, this.y + pad, this.placeholder, t.placeholder);
        }

        if (this.focused && (this.cursor != this.selectionStart || this.cursor != this.selectionEnd)) {
            double selStart = this.x + pad + this.getTextWidth(this.selectionStart) - overflowWidth;
            double selEnd = this.x + pad + this.getTextWidth(this.selectionEnd) - overflowWidth;
            if (selEnd > selStart) {
                s.quad(selStart, this.y + pad, selEnd - selStart, theme.textHeight(), t.textHighlight);
            }
        }

        if (this.caret > 0.0) {
            double cw = Math.max(1.0, BepRender.snap(theme.scale(1.5)));
            s.quad(
                this.x + pad + this.getTextWidth(this.cursor) - overflowWidth,
                this.y + pad,
                cw,
                theme.textHeight(),
                BepColor.fade(this.caretInk, t.accent, this.caret)
            );
        }

        renderer.scissorEnd();
    }

    private class CompletionItem extends WBepLabel implements ICompletionItem {
        private boolean selected;

        public CompletionItem(String text, boolean selected) {
            super(text, false);
            this.selected = selected;
        }

        @Override
        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            if (this.selected) {
                BepGuiTheme theme = this.theme();
                Tones t = theme.tones;
                if (this.parent instanceof WBepTextBox.WCompletions list && list.layered) {
                    BepPlatform.deferredFill(renderer, this, t.rowHover);
                } else {
                    BepRender.fill(this.sink(renderer), this.x, this.y, this.width, this.height, theme.smallRadius(), 15, t.rowHover);
                }
            }

            super.onRender(renderer, mouseX, mouseY, delta);
        }

        public boolean isSelected() {
            return this.selected;
        }

        public void setSelected(boolean selected) {
            this.selected = selected;
        }

        public String getCompletion() {
            return this.text;
        }
    }

    private class WCompletions extends WVerticalList implements BepWidget {
        private boolean layered;

        private WCompletions() {
        }

        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            BepGuiTheme theme = this.theme();
            WBepTextBox.this.completionsFrame = theme.motion.frameId();
            this.layered = BepPlatform.textDeferred() && BepPlatform.vanillaFont(theme) && BepPlatform.deferredFill(renderer, this, theme.tones.popup);
            if (!this.layered) {
                double line = theme.hairline();
                BepPaint.popup(this.sink(renderer), theme.tones, this.x, this.y - line, this.width, this.height + line, theme.radius(), line, 12);
            }
        }
    }
}
