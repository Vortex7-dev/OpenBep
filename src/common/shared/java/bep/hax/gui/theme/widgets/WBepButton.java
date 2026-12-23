package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.style.Tones;
import bep.hax.util.Lang;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.renderer.packer.GuiTexture;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WBepButton extends WButton implements BepWidget {
    private final Touch touch = new Touch();
    private final Color iconInk = new Color();

    public WBepButton(String text, GuiTexture texture) {
        super(text, texture);
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        Tones t = theme.tones;
        BepRender.QuadSink s = this.sink(renderer);
        double pad = this.pad();
        this.touch.step(theme.motion, theme.style.motion, this.hot(this.mouseOver), this.pressed, false);
        if (this.text != null) {
            BepPaint.control(s, theme.style, t, this.x, this.y, this.width, this.height, theme.radius(), theme.hairline(), this.touch, 15);
            renderer.text(Lang.ui(this.text), this.x + this.width / 2.0 - this.textWidth / 2.0, this.y + pad + (this.pressed ? 1 : 0), t.text, false);
        } else {
            double ts = theme.textHeight();
            BepPaint.ghost(s, t, this.x, this.y, this.width, this.height, theme.radius(), this.touch);
            renderer.quad(
                this.x + this.width / 2.0 - ts / 2.0, this.y + pad, ts, ts, this.texture, BepColor.mix(this.iconInk, t.textDim, t.text, this.touch.hover)
            );
        }
    }
}
