package bep.hax.util;

import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import meteordevelopment.meteorclient.renderer.text.VanillaTextRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class FallbackTextRenderer implements TextRenderer {
    private static final FallbackTextRenderer.IsolatedVanillaRenderer ISOLATED = new FallbackTextRenderer.IsolatedVanillaRenderer();
    private final TextRenderer primary;
    private final FallbackTextRenderer.IsolatedVanillaRenderer fallback;

    public FallbackTextRenderer(TextRenderer primary) {
        this.primary = primary;
        this.fallback = ISOLATED;
    }

    public static TextRenderer vanilla() {
        return ISOLATED;
    }

    public static boolean supports(int cp) {
        return cp >= 32 && cp <= 126 || cp >= 160 && cp <= 255 || cp >= 256 && cp <= 383 || cp >= 880 && cp <= 1023 || cp >= 1024 && cp <= 1279 || cp == 8734;
    }

    private TextRenderer rendererFor(int cp) {
        return (TextRenderer)(supports(cp) ? this.primary : this.fallback);
    }

    public void setAlpha(double a) {
        this.primary.setAlpha(a);
        this.fallback.setAlpha(a);
    }

    public void begin(GuiGraphicsExtractor graphics, double scale, boolean scaleOnly, boolean big) {
        if (this.primary.isBuilding()) {
            forceEnd(this.primary);
        }

        if (this.fallback.isBuilding()) {
            forceEnd(this.fallback);
        }

        this.primary.begin(graphics, scale, scaleOnly, big);
        this.fallback.begin(graphics, scale, scaleOnly, big);
    }

    private static void forceEnd(TextRenderer renderer) {
        try {
            renderer.end();
        } catch (Throwable ignored) {
        }
    }

    public double getWidth(String text, int length, boolean shadow) {
        if (text.isEmpty()) {
            return 0.0;
        } else {
            String s = length != text.length() ? text.substring(0, length) : text;
            double width = 0.0;
            int i = 0;
            int n = s.length();

            while (i < n) {
                int cp = s.codePointAt(i);
                TextRenderer r = this.rendererFor(cp);
                int runStart = i;
                i += Character.charCount(cp);

                while (i < n) {
                    int next = s.codePointAt(i);
                    if (this.rendererFor(next) != r) {
                        break;
                    }

                    i += Character.charCount(next);
                }

                String run = s.substring(runStart, i);
                width += r.getWidth(run, run.length(), false);
            }

            return width + (shadow ? 1 : 0);
        }
    }

    public double getHeight(boolean shadow) {
        return Math.max(this.primary.getHeight(shadow), this.fallback.getHeight(shadow));
    }

    public double render(String text, double x, double y, Color color, boolean shadow) {
        if (text.isEmpty()) {
            return 0.0;
        } else {
            double startX = x;
            int i = 0;
            int n = text.length();

            while (i < n) {
                int cp = text.codePointAt(i);
                TextRenderer r = this.rendererFor(cp);
                int runStart = i;
                i += Character.charCount(cp);

                while (i < n) {
                    int next = text.codePointAt(i);
                    if (this.rendererFor(next) != r) {
                        break;
                    }

                    i += Character.charCount(next);
                }

                String run = text.substring(runStart, i);
                r.render(run, x, y, color, shadow);
                x += r.getWidth(run, run.length(), false);
            }

            return x - startX;
        }
    }

    public boolean isBuilding() {
        return this.primary.isBuilding() || this.fallback.isBuilding();
    }

    public void end() {
        if (this.primary.isBuilding()) {
            forceEnd(this.primary);
        }

        if (this.fallback.isBuilding()) {
            forceEnd(this.fallback);
        }
    }

    private static final class IsolatedVanillaRenderer implements TextRenderer {
        private final TextRenderer delegate = VanillaTextRenderer.INSTANCE;

        private IsolatedVanillaRenderer() {
        }

        public void setAlpha(double a) {
            this.delegate.setAlpha(a);
        }

        public void begin(GuiGraphicsExtractor graphics, double scale, boolean scaleOnly, boolean big) {
            this.delegate.begin(graphics, scale, scaleOnly, big);
        }

        public double getWidth(String text, int length, boolean shadow) {
            return this.delegate.getWidth(text, length, shadow);
        }

        public double getHeight(boolean shadow) {
            return this.delegate.getHeight(shadow);
        }

        public double render(String text, double x, double y, Color color, boolean shadow) {
            return this.delegate.render(text, x, y, color, shadow);
        }

        public boolean isBuilding() {
            return this.delegate.isBuilding();
        }

        public void end() {
            this.delegate.end();
        }
    }
}
