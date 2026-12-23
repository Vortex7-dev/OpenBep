package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepColor;
import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.style.Tones;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.pressable.WTriangle;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WBepSection extends WSection implements BepWidget {
    public WBepSection(String title, boolean expanded, WWidget headerWidget) {
        super(title, expanded, headerWidget);
    }

    protected WHeader createHeader() {
        return new WBepSection.WBepHeader(this.title);
    }

    public boolean render(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        if (this.animProgress != (this.expanded ? 1 : 0) && this.motion().moveDt() == Double.POSITIVE_INFINITY) {
            this.animProgress = this.expanded ? 0.999999 : 1.0E-6;
        }

        return super.render(renderer, mouseX, mouseY, delta);
    }

    protected class WBepHeader extends WHeader implements BepWidget {
        private final Touch touch = new Touch();
        private WTriangle triangle;

        public WBepHeader(String title) {
            super(title);
        }

        public void init() {
            this.add(this.theme.horizontalSeparator(this.title)).expandX();
            if (WBepSection.this.headerWidget != null) {
                this.add(WBepSection.this.headerWidget);
            }

            this.triangle = new WBepSection.WBepHeader.WHeaderTriangle();
            this.triangle.theme = this.theme;
            WBepSection.WBepHeader rec$ = this;
            this.triangle.action = () -> rec$.onClick();
            this.add(this.triangle);
        }

        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            BepGuiTheme theme = this.theme();
            this.touch.step(theme.motion, theme.style.motion, this.hot(this.mouseOver), false, false);
            this.triangle.rotation = (1.0 - WBepSection.this.animProgress) * -90.0;
            BepPaint.row(
                this.sink(renderer),
                theme.style,
                theme.tones,
                this.x,
                this.y,
                this.width,
                this.height,
                theme.smallRadius(),
                this.touch.hover,
                0.0,
                0.0,
                this.x,
                this.width
            );
        }

        private class WHeaderTriangle extends WTriangle implements BepWidget {
            private final Color ink = new Color();

            private WHeaderTriangle() {
            }

            protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
                Tones t = this.tones();
                renderer.rotatedQuad(
                    this.x,
                    this.y,
                    this.width,
                    this.height,
                    this.rotation,
                    GuiRenderer.TRIANGLE,
                    BepColor.mix(this.ink, t.textDim, t.text, WBepHeader.this.touch.hover)
                );
            }
        }
    }
}
