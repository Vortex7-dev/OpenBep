package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPlatform;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.style.Tones;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.fabricmc.loader.api.FabricLoader;

public class WBepBrand extends WWidget implements BepWidget {
    private static final String NAME = "BepHax";
    private static final String[] GLYPHS = new String[]{"B", "e", "p", "H", "a", "x"};
    private static final String VERSION = FabricLoader.getInstance()
        .getModContainer("bephax")
        .map(mod -> mod.getMetadata().getVersion().getFriendlyString())
        .orElse("");
    private final Color[] inks = new Color[GLYPHS.length];
    private final double[] glyphX = new double[GLYPHS.length];
    private double nameWidth;

    public WBepBrand() {
        for (int i = 0; i < this.inks.length; i++) {
            this.inks[i] = new Color();
        }
    }

    private double gap() {
        return this.theme.scale(5.0);
    }

    protected void onCalculateSize() {
        this.nameWidth = this.theme.textWidth("BepHax", "BepHax".length(), true);

        for (int i = 0; i < GLYPHS.length; i++) {
            this.glyphX[i] = this.theme.textWidth("BepHax", i, true);
        }

        this.width = this.nameWidth;
        if (!VERSION.isEmpty()) {
            this.width = this.width + (this.gap() + this.theme.textWidth(VERSION));
        }

        this.height = this.theme.textHeight(true);
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        Tones t = theme.tones;
        if (BepPlatform.vanillaFont(theme)) {
            renderer.text("BepHax", this.x, this.y, t.accent2, true);
        } else {
            for (int i = 0; i < GLYPHS.length; i++) {
                BepColor.mix(this.inks[i], t.title, t.accent2, i / (GLYPHS.length - 1.0));
                renderer.text(GLYPHS[i], this.x + this.glyphX[i], this.y, this.inks[i], true);
            }
        }

        if (!VERSION.isEmpty()) {
            renderer.text(VERSION, this.x + this.nameWidth + this.gap(), this.y + this.height - theme.textHeight(), t.textDim, false);
        }
    }
}
