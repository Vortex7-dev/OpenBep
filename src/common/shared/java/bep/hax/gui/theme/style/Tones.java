package bep.hax.gui.theme.style;

import bep.hax.gui.theme.BepColor;
import meteordevelopment.meteorclient.utils.render.color.Color;

public final class Tones {
    public boolean flat;
    public boolean faded;
    public final Color accent = new Color();
    public final Color accent2 = new Color();
    public final Color checkOn = new Color();
    public final Color checkOff = new Color();
    public final Color plus = new Color();
    public final Color minus = new Color();
    public final Color favorite = new Color();
    public final Color text = new Color();
    public final Color textDim = new Color();
    public final Color textHighlight = new Color();
    public final Color title = new Color();
    public final Color loggedIn = new Color();
    public final Color placeholder = new Color();
    public final Color window = new Color();
    public final Color header = new Color();
    public final Color control = new Color();
    public final Color controlHover = new Color();
    public final Color controlPress = new Color();
    public final Color rowHover = new Color();
    public final Color rowActive = new Color();
    public final Color shadow = new Color();
    public final Color outline = new Color();
    public final Color outlineHover = new Color();
    public final Color outlinePress = new Color();
    public final Color sepText = new Color();
    public final Color sepCenter = new Color();
    public final Color sepEdge = new Color();
    public final Color scrollbar = new Color();
    public final Color scrollbarHover = new Color();
    public final Color scrollbarPress = new Color();
    public final Color handle = new Color();
    public final Color handleHover = new Color();
    public final Color handlePress = new Color();
    public final Color sliderLeft = new Color();
    public final Color sliderRight = new Color();
    public final Color onAccent = new Color();
    public final Color onCheck = new Color();
    public final Color textOff = new Color();
    public final Color dotOff = new Color();
    public final Color knobOff = new Color();
    public final Color accentSoft = new Color();
    public final Color accentEdge = new Color();
    public final Color accentHalo = new Color();
    public final Color glow = new Color();
    public final Color headerTL = new Color();
    public final Color headerTR = new Color();
    public final Color headerBR = new Color();
    public final Color headerBL = new Color();
    public final Color bodyTL = new Color();
    public final Color bodyTR = new Color();
    public final Color bodyBR = new Color();
    public final Color bodyBL = new Color();
    public final Color divider = new Color(255, 255, 255, 15);
    public final Color popup = new Color();
    public final Color scrim = new Color(0, 0, 0, 0);
    public final Color pressShade = new Color(0, 0, 0, 20);

    public Tones() {
    }

    public static Tones fromPalette(BepStyle style) {
        Tones t = new Tones();
        Palette p = style.palette;
        BepColor.set(t.accent, p.accent);
        BepColor.set(t.accent2, p.accent2);
        BepColor.set(t.checkOn, p.checkOn);
        BepColor.set(t.checkOff, p.checkOff);
        BepColor.set(t.plus, p.plus);
        BepColor.set(t.minus, p.minus);
        BepColor.set(t.favorite, p.favorite);
        BepColor.set(t.text, p.text);
        BepColor.set(t.textDim, p.textDim);
        BepColor.set(t.textHighlight, p.textHighlight);
        BepColor.set(t.title, p.title);
        BepColor.set(t.loggedIn, p.loggedIn);
        BepColor.set(t.placeholder, p.placeholder);
        BepColor.set(t.window, p.window);
        BepColor.set(t.header, p.header);
        BepColor.set(t.control, p.control);
        BepColor.set(t.controlHover, p.controlHover);
        BepColor.set(t.controlPress, p.controlPress);
        BepColor.set(t.rowHover, p.rowHover);
        BepColor.set(t.rowActive, p.rowActive);
        BepColor.set(t.shadow, p.shadow);
        BepColor.set(t.outline, p.outline);
        BepColor.set(t.outlineHover, p.outlineHover);
        BepColor.set(t.outlinePress, p.outlinePress);
        BepColor.set(t.sepText, p.sepText);
        BepColor.set(t.sepCenter, p.sepCenter);
        BepColor.set(t.sepEdge, p.sepEdge);
        BepColor.set(t.scrollbar, p.scrollbar);
        BepColor.set(t.scrollbarHover, p.scrollbarHover);
        BepColor.set(t.scrollbarPress, p.scrollbarPress);
        BepColor.set(t.handle, p.handle);
        BepColor.set(t.handleHover, p.handleHover);
        BepColor.set(t.handlePress, p.handlePress);
        BepColor.set(t.sliderLeft, p.sliderLeft);
        BepColor.set(t.sliderRight, p.sliderRight);
        t.derive(style, style.defaults.backdropDim);
        return t;
    }

    public void derive(BepStyle style, int dimPercent) {
        BepColor.inkOn(this.onAccent, this.accent);
        BepColor.inkOn(this.onCheck, this.checkOn);
        BepColor.fade(this.textOff, this.text, 0.72);
        BepColor.fade(this.dotOff, this.text, 0.26);
        this.knobOff.set(this.textDim);
        this.tint(this.accentSoft, 31);
        this.tint(this.accentEdge, 96);
        this.tint(this.accentHalo, 70);
        this.tint(this.glow, 36);
        boolean tinted = style.skin.header == Skin.Header.TintStrip;
        BepColor.mixRgb(this.headerTL, this.header, this.accent, tinted ? 0.08 : 0.0);
        BepColor.mixRgb(this.headerTR, this.header, this.accent, tinted ? 0.05 : 0.0);
        BepColor.mixRgb(this.headerBR, this.header, this.accent, tinted ? 0.02 : 0.0);
        BepColor.mixRgb(this.headerBL, this.header, this.accent, tinted ? 0.05 : 0.0);
        int lift = style.skin.bodyLift;
        BepColor.lift(this.bodyTL, this.window, lift);
        BepColor.lift(this.bodyTR, this.window, lift / 2);
        this.bodyBR.set(this.window);
        BepColor.lift(this.bodyBL, this.window, lift / 2);
        this.popup.set(this.header.r, this.header.g, this.header.b, Math.max(this.header.a, 245));
        this.scrim.set(0, 0, 0, (int)Math.round(255 * dimPercent / 100.0));
    }

    private void tint(Color out, int alpha) {
        out.set(this.accent.r, this.accent.g, this.accent.b, (int)Math.round(alpha * this.accent.a / 255.0));
    }
}
