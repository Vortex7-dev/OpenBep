package bep.hax.gui.theme;

import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;

public final class BepLayer {
    private BepLayer() {
    }

    public static boolean begin(GuiRenderer renderer, BepGuiTheme theme, double x, double y, double w, double h, double alpha) {
        if (alpha >= 1.0) {
            return false;
        } else {
            Session session = theme.session;
            renderer.scissorStart(x, y, w, h);
            session.pushLayer(Math.max(alpha, 0.0));
            applyAlpha(renderer, theme);
            return true;
        }
    }

    public static void end(GuiRenderer renderer, BepGuiTheme theme) {
        Session session = theme.session;
        renderer.scissorEnd();
        session.popLayer();
        applyAlpha(renderer, theme);
    }

    private static void applyAlpha(GuiRenderer renderer, BepGuiTheme theme) {
        Session session = theme.session;
        double alpha = session.baseAlpha * session.layerAlpha();
        renderer.setAlpha(alpha);
        theme.tones.faded = alpha < 1.0;
    }
}
