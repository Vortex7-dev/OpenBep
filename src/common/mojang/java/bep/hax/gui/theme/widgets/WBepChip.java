package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.style.MotionSpec;
import bep.hax.gui.theme.style.Tones;
import bep.hax.util.Lang;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.pressable.WPressable;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.world.item.ItemStack;

public class WBepChip extends WPressable implements BepWidget {
    private static final double SIDE = 12.0;
    private static final double ICON = 16.0;
    private static final double ICON_SIDE = 8.0;
    private static final double ICON_GAP = 6.0;
    public boolean selected;
    private final String text;
    private final ItemStack icon;
    private final Touch touch = new Touch();
    private final Color ink = new Color();
    private final Runnable iconTask = this::drawIcon;
    private GuiRenderer renderer;
    private double iconX;
    private double iconY;
    private String label;
    private double labelWidth;
    private double selection = -1.0;

    public WBepChip(String text) {
        this(text, null);
    }

    public WBepChip(String text, ItemStack icon) {
        this.text = text;
        this.icon = icon;
    }

    private double lead() {
        return this.icon != null ? this.theme.scale(30.0) : this.theme.scale(12.0);
    }

    protected void onCalculateSize() {
        double rowPad = this.theme.scale(this.style().geo.rowPad);
        this.label = Lang.ui(this.text);
        this.labelWidth = this.theme.textWidth(this.label);
        this.width = this.lead() + this.labelWidth + this.theme.scale(12.0);
        this.height = rowPad + this.theme.textHeight() + rowPad;
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        MotionSpec spec = theme.style.motion;
        Motion m = theme.motion;
        Tones t = theme.tones;
        this.touch.step(m, spec, this.hot(this.mouseOver), this.pressed, false);
        this.selection = this.selection < 0.0 ? (this.selected ? 1 : 0) : Ease.approach(this.selection, this.selected ? 1.0 : 0.0, m.fadeDt(), spec.focusTau);
        BepPaint.chip(this.sink(renderer), t, this.x, this.y, this.width, this.height, this.touch.hover, this.selection);
        if (this.icon != null) {
            double size = theme.scale(16.0);
            this.iconX = this.x + theme.scale(8.0);
            this.iconY = this.y + BepRender.snap((this.height - size) / 2.0);
            this.renderer = renderer;
            renderer.post(this.iconTask);
        }

        BepColor.mix(this.ink, t.textDim, t.text, this.touch.hover);
        BepColor.mix(this.ink, this.ink, t.onAccent, this.selection);
        renderer.text(this.label, this.x + this.lead(), this.y + (this.height - theme.textHeight()) / 2.0, this.ink, false);
    }

    private void drawIcon() {
        this.renderer.item(this.icon, (int)this.iconX, (int)this.iconY, (float)this.theme.scale(1.0), false);
    }
}
