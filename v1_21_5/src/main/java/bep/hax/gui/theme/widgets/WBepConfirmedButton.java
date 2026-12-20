package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.style.MotionSpec;
import bep.hax.gui.theme.style.Tones;
import bep.hax.util.Lang;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.renderer.packer.GuiTexture;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.utils.render.color.Color;

/**
 * Confirm-on-second-press button. Meteor only ships WConfirmedButton from 1.21.8 on,
 * so the confirmation state lives here and the widget extends the plain WButton.
 */
public class WBepConfirmedButton extends WButton implements BepWidget {
    private final Touch touch = new Touch();
    private final Color ink = new Color();
    private double armed;
    protected boolean pressedOnce;
    protected String confirmText;

    public WBepConfirmedButton(String text, String confirmText, GuiTexture texture) {
        super(text, texture);
        this.confirmText = confirmText;
    }

    @Override
    public boolean onMouseClicked(double mouseX, double mouseY, int button, boolean used) {
        boolean pressed = super.onMouseClicked(mouseX, mouseY, button, used);
        if (!pressed) {
            this.pressedOnce = false;
            this.invalidate();
        }

        return pressed;
    }

    @Override
    public boolean onMouseReleased(double mouseX, double mouseY, int button) {
        if (this.pressed && this.pressedOnce) {
            super.onMouseReleased(mouseX, mouseY, button);
        }

        this.pressedOnce = this.pressed;
        this.invalidate();
        this.pressed = false;
        return false;
    }

    @Override
    public String getText() {
        return this.pressedOnce ? this.confirmText : this.text;
    }

    public void set(String text, String confirmText) {
        super.set(text);
        this.confirmText = confirmText;
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        MotionSpec spec = theme.style.motion;
        Tones t = theme.tones;
        BepRender.QuadSink s = this.sink(renderer);
        double pad = this.pad();
        double radius = theme.radius();
        this.touch.step(theme.motion, spec, this.hot(this.mouseOver), this.pressed, false);
        this.armed = Ease.approach(this.armed, this.pressedOnce ? 1.0 : 0.0, theme.motion.fadeDt(), spec.pressTau);
        String text = Lang.ui(this.getText());
        if (text != null) {
            BepPaint.control(s, theme.style, t, this.x, this.y, this.width, this.height, radius, theme.hairline(), this.touch, 15);
            BepPaint.alarm(s, t, this.x, this.y, this.width, this.height, radius, theme.hairline(), this.armed, true);
            renderer.text(
                text,
                this.x + this.width / 2.0 - this.textWidth / 2.0,
                this.y + pad + (this.pressed ? 1 : 0),
                BepColor.mix(this.ink, t.text, t.minus, this.armed),
                false
            );
        } else {
            double ts = theme.textHeight();
            BepPaint.ghost(s, t, this.x, this.y, this.width, this.height, radius, this.touch);
            BepPaint.alarm(s, t, this.x, this.y, this.width, this.height, radius, theme.hairline(), this.armed, true);
            BepColor.mix(this.ink, t.textDim, t.text, this.touch.hover);
            renderer.quad(this.x + this.width / 2.0 - ts / 2.0, this.y + pad, ts, ts, this.texture, BepColor.mix(this.ink, this.ink, t.minus, this.armed));
        }
    }
}
