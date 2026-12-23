package bep.hax.gui.theme;

import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.style.BepStyle;
import bep.hax.gui.theme.style.Tones;
import meteordevelopment.meteorclient.gui.GuiTheme;

public abstract class BepStyledTheme extends GuiTheme {
    public final BepStyle style;
    public final Motion motion = new Motion();
    public final Tones tones = new Tones();
    public final Session session = new Session();

    protected BepStyledTheme(String name, BepStyle style) {
        super(name);
        this.style = style;
    }
}
