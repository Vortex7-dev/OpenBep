package bep.hax.gui.theme.compact;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.layout.TextFit;
import bep.hax.gui.theme.style.Tones;
import bep.hax.util.Lang;
import java.util.List;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.pressable.WPressable;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.world.item.ItemStack;

public class WCompactHeader extends WPressable implements BepWidget {
    private static final double SIDE = 6.0;
    private static final double GAP = 4.0;
    private static final double ICON = 16.0;
    private final String text;
    private final ItemStack icon;
    private final List<Module> modules;
    private final boolean open;
    private final Touch touch = new Touch();
    private final Color ink = new Color();
    private final Color arrowInk = new Color();
    private final Runnable iconTask = this::drawIcon;
    private GuiRenderer renderer;
    private double iconX;
    private double iconY;
    private String label;
    private String shown;
    private double reserve;
    private String tally = "";
    private double tallyWidth;
    private int counted = -1;

    public WCompactHeader(String text, ItemStack icon, List<Module> modules, boolean open) {
        this.text = text;
        this.icon = icon;
        this.modules = modules;
        this.open = open;
    }

    private double lead() {
        return this.theme.scale(6.0) + this.theme.textHeight() + this.theme.scale(4.0) + (this.icon != null ? this.theme.scale(20.0) : 0.0);
    }

    private String tally() {
        int count = 0;

        for (int i = 0; i < this.modules.size(); i++) {
            if (this.modules.get(i).isActive()) {
                count++;
            }
        }

        if (count != this.counted) {
            this.counted = count;
            this.tally = count + "/" + this.modules.size();
            this.tallyWidth = this.theme.textWidth(this.tally);
        }

        return this.tally;
    }

    protected void onCalculateSize() {
        BepGuiTheme theme = this.theme();
        double pad = theme.scale(theme.style.geo.rowPad);
        int total = this.modules.size();
        this.label = Lang.ui(this.text);
        this.reserve = theme.textWidth(total + "/" + total);
        this.counted = -1;
        this.width = this.lead() + theme.textWidth(this.label) + theme.scale(4.0) + this.reserve + theme.scale(6.0);
        this.height = pad + theme.textHeight() + pad;
    }

    protected void onCalculateWidgetPositions() {
        BepGuiTheme theme = this.theme();
        this.shown = TextFit.cut(this.label, this.width - this.lead() - theme.scale(4.0) - this.reserve - theme.scale(6.0), theme::textWidth);
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        Tones t = theme.tones;
        double textH = theme.textHeight();
        this.touch.step(theme.motion, theme.style.motion, this.hot(this.mouseOver), this.pressed, false);
        BepPaint.strip(this.sink(renderer), t, this.x, this.y, this.width, this.height, theme.hairline(), this.touch.hover, this.touch.press);
        double ty = this.y + BepRender.snap((this.height - textH) / 2.0);
        renderer.rotatedQuad(
            this.x + theme.scale(6.0),
            ty,
            textH,
            textH,
            this.open ? 0.0 : -90.0,
            GuiRenderer.TRIANGLE,
            BepColor.mix(this.arrowInk, t.textDim, t.text, this.touch.hover)
        );
        if (this.icon != null) {
            double size = theme.scale(16.0);
            this.iconX = this.x + theme.scale(6.0) + textH + theme.scale(4.0);
            this.iconY = this.y + BepRender.snap((this.height - size) / 2.0);
            this.renderer = renderer;
            renderer.post(this.iconTask);
        }

        String count = this.tally();
        renderer.text(this.shown, this.x + this.lead(), ty, BepColor.mix(this.ink, t.text, t.title, this.touch.hover), false);
        renderer.text(count, this.x + this.width - theme.scale(6.0) - this.tallyWidth, ty, t.textDim, false);
    }

    private void drawIcon() {
        this.renderer.item(this.icon, (int)this.iconX, (int)this.iconY, (float)this.theme.scale(1.0), false);
    }
}
