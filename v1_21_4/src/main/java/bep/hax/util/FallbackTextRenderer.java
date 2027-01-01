package bep.hax.util;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import meteordevelopment.meteorclient.renderer.text.VanillaTextRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.font.TextRenderer.TextLayerType;
import net.minecraft.client.render.VertexConsumerProvider.Immediate;
import org.joml.Matrix4f;

public final class FallbackTextRenderer implements TextRenderer {
    private static final FallbackTextRenderer.IsolatedVanillaRenderer ISOLATED = new FallbackTextRenderer.IsolatedVanillaRenderer();
    private final TextRenderer primary;
    private final FallbackTextRenderer.IsolatedVanillaRenderer fallback;

    public FallbackTextRenderer(TextRenderer primary) {
        this.primary = primary;
        this.fallback = ISOLATED;
    }

    private static FallbackTextRenderer gui;

    /** Keeps Meteor's font in menus and uses the game's font only for the glyphs it lacks. */
    public static TextRenderer forGui(TextRenderer selected) {
        if (selected == VanillaTextRenderer.INSTANCE) return selected;
        if (gui == null || gui.primary != selected) gui = new FallbackTextRenderer(selected);
        return gui;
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

    public void begin(double scale, boolean scaleOnly, boolean big) {
        if (this.primary.isBuilding()) {
            forceEnd(this.primary);
        }

        if (this.fallback.isBuilding()) {
            forceEnd(this.fallback);
        }

        this.primary.begin(scale, scaleOnly, big);
        this.fallback.begin(scale, scaleOnly, big);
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
        }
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

    public double getHeight(boolean shadow) {
        return Math.max(this.primary.getHeight(shadow), this.fallback.getHeight(shadow));
    }

    public double render(String text, double x, double y, Color color, boolean shadow) {
        if (text.isEmpty()) {
            return 0.0;
        }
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

        return x;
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

    public void end(net.minecraft.client.util.math.MatrixStack matrices) {
        this.end();
    }

    private static final class IsolatedVanillaRenderer implements TextRenderer {
        private final BufferAllocator buffer = new BufferAllocator(2048);
        private final Immediate immediate = VertexConsumerProvider.immediate(this.buffer);
        private final Matrix4f glyphMatrix = new Matrix4f();
        private double scale = 2.0;
        private boolean building;
        private double alpha = 1.0;

        private IsolatedVanillaRenderer() {
        }

        public void setAlpha(double a) {
            this.alpha = a;
        }

        public void begin(double scale, boolean scaleOnly, boolean big) {
            if (this.building) {
                this.end();
            }

            this.scale = scale * 2.0;
            this.building = true;
        }

        public double getWidth(String text, int length, boolean shadow) {
            if (text.isEmpty()) {
                return 0.0;
            }
            if (length != text.length()) {
                text = text.substring(0, length);
            }

            return (MeteorClient.mc.textRenderer.getWidth(text) + (shadow ? 1 : 0)) * this.scale;
        }

        public double getHeight(boolean shadow) {
            return (9 + (shadow ? 1 : 0)) * this.scale;
        }

        public double render(String text, double x, double y, Color color, boolean shadow) {
            boolean wasBuilding = this.building;
            if (!wasBuilding) {
                this.begin();
            }

            x += 0.5 * this.scale;
            y += 0.5 * this.scale;
            x = Math.round(x);
            y = Math.round(y);
            int preA = color.a;
            color.a = (int)(color.a / 255.0 * this.alpha * 255.0);
            this.glyphMatrix.scaling((float)this.scale, (float)this.scale, 1.0F);
            MeteorClient.mc
                .textRenderer
                .draw(
                    text,
                    (float)(x / this.scale),
                    (float)(y / this.scale),
                    color.getPacked(),
                    shadow,
                    this.glyphMatrix,
                    this.immediate,
                    TextLayerType.NORMAL,
                    0,
                    15728880
                );
            double x2 = x / this.scale + MeteorClient.mc.textRenderer.getWidth(text);
            color.a = preA;
            if (!wasBuilding) {
                this.end();
            }

            return (x2 - 1.0) * this.scale;
        }

        public boolean isBuilding() {
            return this.building;
        }

        public void end() {
            if (this.building) {
                try {
                    this.immediate.draw();
                } finally {
                    this.scale = 2.0;
                    this.building = false;
                }
            }
        }

        public void end(net.minecraft.client.util.math.MatrixStack matrices) {
            this.end();
        }
    }
}
