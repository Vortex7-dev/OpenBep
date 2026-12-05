package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Touch;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.containers.WView;

public class WBepView extends WView implements BepWidget {
    private final Touch touch = new Touch();

    public WBepView() {
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        if (this.canScroll && this.hasScrollBar) {
            BepGuiTheme theme = this.theme();
            this.touch.step(theme.motion, theme.style.motion, this.handleMouseOver, this.focused, false);
            double rest = BepRender.hairline(theme.scale(theme.style.geo.scrollThumb));
            double wide = Math.max(rest, this.handleWidth() - 2.0);
            double w = BepRender.snap(rest + (wide - rest) * Math.min(Math.max(this.touch.hover, this.touch.press), 1.0));
            BepPaint.scrollThumb(
                this.sink(renderer),
                theme.style,
                theme.tones,
                this.handleX() + BepRender.snap((this.handleWidth() - w) / 2.0),
                this.handleY(),
                w,
                this.handleHeight(),
                this.touch
            );
        }
    }
}
