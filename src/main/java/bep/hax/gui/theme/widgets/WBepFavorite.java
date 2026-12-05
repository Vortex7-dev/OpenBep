package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.style.Tones;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.pressable.WFavorite;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WBepFavorite extends WFavorite implements BepWidget {
    private static final double POP_SECONDS = 0.22;
    private static final double POP_GROWTH = 0.2;
    private final Touch touch = new Touch();
    private final Color ink = new Color();
    private boolean wasChecked;
    private double pop = 1.0;

    public WBepFavorite(boolean checked) {
        super(checked);
        this.wasChecked = checked;
    }

    protected Color getColor() {
        Tones t = this.tones();
        return this.checked ? t.favorite : BepColor.mix(this.ink, t.textDim, t.text, this.touch.hover);
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        this.touch.step(theme.motion, theme.style.motion, this.hot(this.mouseOver), this.pressed, false);
        if (this.checked && !this.wasChecked) {
            this.pop = 0.0;
        }

        this.wasChecked = this.checked;
        this.pop = Ease.ramp(this.pop, 1.0, theme.motion.moveDt(), 0.22);
        double pad = this.pad();
        double s = theme.textHeight();
        double size = s * (1.0 + 0.2 * Math.sin(Math.PI * this.pop));
        double cx = this.x + pad + s / 2.0;
        double cy = this.y + pad + s / 2.0;
        renderer.quad(cx - size / 2.0, cy - size / 2.0, size, size, this.checked ? GuiRenderer.FAVORITE_YES : GuiRenderer.FAVORITE_NO, this.getColor());
    }
}
