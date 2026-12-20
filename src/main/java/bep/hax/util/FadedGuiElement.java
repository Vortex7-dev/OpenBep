package bep.hax.util;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;

public final class FadedGuiElement implements GuiElementRenderState {
    private final GuiElementRenderState delegate;
    private final float alpha;
    private final boolean premultiplied;

    public FadedGuiElement(GuiElementRenderState delegate, float alpha) {
        this.delegate = delegate;
        this.alpha = alpha;
        this.premultiplied = delegate.pipeline() == RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA;
    }

    public void buildVertices(VertexConsumer vertices) {
        this.delegate.buildVertices(new FadedGuiElement.AlphaScaler(vertices, this.alpha, this.premultiplied));
    }

    public RenderPipeline pipeline() {
        return this.delegate.pipeline();
    }

    public TextureSetup textureSetup() {
        return this.delegate.textureSetup();
    }

    public ScreenRectangle scissorArea() {
        return this.delegate.scissorArea();
    }

    public ScreenRectangle bounds() {
        return this.delegate.bounds();
    }

    private record AlphaScaler(VertexConsumer delegate, float alpha, boolean premultiplied) implements VertexConsumer {
        private int scale(int channel) {
            int scaled = Math.round(channel * this.alpha);
            return scaled < 0 ? 0 : Math.min(scaled, 255);
        }

        public VertexConsumer setColor(int red, int green, int blue, int a) {
            if (this.premultiplied) {
                this.delegate.setColor(this.scale(red), this.scale(green), this.scale(blue), this.scale(a));
            } else {
                this.delegate.setColor(red, green, blue, this.scale(a));
            }

            return this;
        }

        public VertexConsumer setColor(int argb) {
            return this.setColor(argb >>> 16 & 0xFF, argb >>> 8 & 0xFF, argb & 0xFF, argb >>> 24 & 0xFF);
        }

        public VertexConsumer addVertex(float x, float y, float z) {
            this.delegate.addVertex(x, y, z);
            return this;
        }

        public VertexConsumer setUv(float u, float v) {
            this.delegate.setUv(u, v);
            return this;
        }

        public VertexConsumer setUv1(int u, int v) {
            this.delegate.setUv1(u, v);
            return this;
        }

        public VertexConsumer setUv3(float u, float v) {
            this.delegate.setUv3(u, v);
            return this;
        }

        public VertexConsumer setUv2(int u, int v) {
            this.delegate.setUv2(u, v);
            return this;
        }

        public VertexConsumer setNormal(float x, float y, float z) {
            this.delegate.setNormal(x, y, z);
            return this;
        }

        public VertexConsumer setLineWidth(float width) {
            this.delegate.setLineWidth(width);
            return this;
        }
    }
}
