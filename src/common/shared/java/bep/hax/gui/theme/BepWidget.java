package bep.hax.gui.theme;

import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.style.BepStyle;
import bep.hax.gui.theme.style.Tones;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.utils.BaseWidget;
import meteordevelopment.meteorclient.utils.Utils;

public interface BepWidget extends BaseWidget {
    default BepGuiTheme theme() {
        return (BepGuiTheme)this.getTheme();
    }

    default BepStyle style() {
        return this.theme().style;
    }

    default Tones tones() {
        return this.theme().tones;
    }

    default Motion motion() {
        return this.theme().motion;
    }

    default BepRender.QuadSink sink(GuiRenderer renderer) {
        return BepRender.sink(renderer);
    }

    default boolean hot(boolean mouseOver) {
        return mouseOver && !this.theme().disableHoverColor;
    }

    default double staggerAt(double x, double y) {
        return switch (this.style().motion.stagger) {
            case None -> 0.0;
            case X -> x / Utils.getWindowWidth();
            case Diagonal -> (x + y) / (Utils.getWindowWidth() + Utils.getWindowHeight());
        };
    }
}
