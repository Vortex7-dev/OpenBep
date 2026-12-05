package bep.hax.gui.theme.rail;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.layout.TextFit;
import bep.hax.gui.theme.style.BepStyle;
import bep.hax.gui.theme.style.Tones;
import bep.hax.util.Lang;
import java.util.List;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.pressable.WPressable;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.world.item.ItemStack;

public class WRailCategory extends WPressable implements BepWidget {
    private static final double SIDE = 12.0;
    private static final double ICON = 20.0;
    private static final double GAP = 8.0;
    public final String key;
    public final Category category;
    public boolean marked;
    public Runnable select;
    private final String text;
    private final ItemStack icon;
    private final List<Module> modules;
    private final Touch touch = new Touch();
    private final Color ink = new Color();
    private final Runnable iconTask = this::drawIcon;
    private GuiRenderer renderer;
    private double iconX;
    private double iconY;
    private String label;
    private String shown;
    private double reserve;
    private double mark = -1.0;
    private String tally = "";
    private double tallyWidth;
    private int counted = -1;

    public WRailCategory(String key, Category category, String text, ItemStack icon, List<Module> modules) {
        this.key = key;
        this.category = category;
        this.text = text;
        this.icon = icon;
        this.modules = modules;
    }

    public String heading() {
        return Lang.ui(this.text);
    }

    public String tally() {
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

    private double lead() {
        return this.theme.scale(12.0) + (this.icon != null ? this.theme.scale(28.0) : 0.0);
    }

    protected void onCalculateSize() {
        BepGuiTheme theme = this.theme();
        double pad = theme.scale(theme.style.geo.rowPad);
        int total = this.modules.size();
        this.label = this.heading();
        this.reserve = theme.textWidth(total + "/" + total);
        this.counted = -1;
        this.width = this.lead() + theme.textWidth(this.label) + theme.scale(8.0) + this.reserve + theme.scale(12.0);
        this.height = pad + theme.textHeight() + pad;
    }

    protected void onCalculateWidgetPositions() {
        BepGuiTheme theme = this.theme();
        this.shown = TextFit.cut(this.label, this.width - this.lead() - theme.scale(8.0) - this.reserve - theme.scale(12.0), theme::textWidth);
    }

    protected void onPressed(int button) {
        if (button == 0 && this.select != null) {
            this.select.run();
        }
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepStyle st = theme.style;
        Motion m = theme.motion;
        Tones t = theme.tones;
        this.touch.step(m, st.motion, this.hot(this.mouseOver), this.pressed, false);
        this.mark = this.mark < 0.0 ? (this.marked ? 1 : 0) : Ease.approach(this.mark, this.marked ? 1.0 : 0.0, m.fadeDt(), st.motion.focusTau);
        BepPaint.row(
            this.sink(renderer),
            st,
            t,
            this.x,
            this.y,
            this.width,
            this.height,
            theme.smallRadius(),
            this.touch.hover * (1.0 - this.mark),
            this.touch.press,
            0.0,
            this.x,
            this.width
        );
        if (this.icon != null) {
            double size = theme.scale(20.0);
            this.iconX = this.x + theme.scale(12.0);
            this.iconY = this.y + BepRender.snap((this.height - size) / 2.0);
            this.renderer = renderer;
            renderer.post(this.iconTask);
        }

        double ty = this.y + BepRender.snap((this.height - theme.textHeight()) / 2.0);
        String count = this.tally();
        BepColor.mix(this.ink, t.textDim, t.text, this.touch.hover);
        BepColor.mix(this.ink, this.ink, t.title, this.mark);
        renderer.text(this.shown, this.x + this.lead(), ty, this.ink, false);
        renderer.text(count, this.x + this.width - theme.scale(12.0) - this.tallyWidth, ty, t.textDim, false);
    }

    private void drawIcon() {
        this.renderer.item(this.icon, (int)this.iconX, (int)this.iconY, (float)this.theme.scale(1.25), false);
    }
}
