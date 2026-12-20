package bep.hax.util;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.texture.TextureSetup;
import net.minecraft.client.gui.render.state.SimpleGuiElementRenderState;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.gui.ScreenRect;

public final class FadedGuiElement implements SimpleGuiElementRenderState {
    private final SimpleGuiElementRenderState delegate;
    private final float alpha;
    private final boolean premultiplied;

    public FadedGuiElement(SimpleGuiElementRenderState delegate, float alpha) {
        this.delegate = delegate;
        this.alpha = alpha;
        this.premultiplied = delegate.pipeline() == RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA;
    }

    public void setupVertices(VertexConsumer vertices) {
        this.delegate.setupVertices(new FadedGuiElement.AlphaScaler(vertices, this.alpha, this.premultiplied));
    }

    public RenderPipeline pipeline() {
        return this.delegate.pipeline();
    }

    public TextureSetup textureSetup() {
        return this.delegate.textureSetup();
    }

    public ScreenRect scissorArea() {
        return this.delegate.scissorArea();
    }

    public ScreenRect bounds() {
        return this.delegate.bounds();
    }

    private record AlphaScaler(VertexConsumer delegate, float alpha, boolean premultiplied) implements VertexConsumer {
        private int scale(int channel) {
            int scaled = Math.round(channel * this.alpha);
            return scaled < 0 ? 0 : Math.min(scaled, 255);
        }

        public VertexConsumer color(int red, int green, int blue, int a) {
            if (this.premultiplied) {
                this.delegate.color(this.scale(red), this.scale(green), this.scale(blue), this.scale(a));
            } else {
                this.delegate.color(red, green, blue, this.scale(a));
            }

            return this;
        }

        public VertexConsumer color(int argb) {
            return this.color(argb >>> 16 & 0xFF, argb >>> 8 & 0xFF, argb & 0xFF, argb >>> 24 & 0xFF);
        }

        public VertexConsumer vertex(float x, float y, float z) {
            this.delegate.vertex(x, y, z);
            return this;
        }

        public VertexConsumer texture(float u, float v) {
            this.delegate.texture(u, v);
            return this;
        }

        public VertexConsumer overlay(int u, int v) {
            this.delegate.overlay(u, v);
            return this;
        }

        public VertexConsumer light(int u, int v) {
            this.delegate.light(u, v);
            return this;
        }

        public VertexConsumer normal(float x, float y, float z) {
            this.delegate.normal(x, y, z);
            return this;
        }

        public VertexConsumer lineWidth(float width) {
            this.delegate.lineWidth(width);
            return this;
        }
    }
}
