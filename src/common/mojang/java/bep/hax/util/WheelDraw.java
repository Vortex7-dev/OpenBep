package bep.hax.util;

import net.minecraft.client.gui.GuiGraphicsExtractor;

// Horizontal-run fills shared by the radial menus (EmoteWheel, WheelPicker): a filled circle and
// a ring cost one context.fill per run of equal width instead of one per pixel.
public final class WheelDraw {
    private WheelDraw() {
    }

    public static void filledCircle(GuiGraphicsExtractor context, int centerX, int centerY, int radius, int packedColor) {
        int radiusSq = radius * radius;
        int runX = -1;
        int runTop = 0;

        for (int y = -radius; y <= radius; y++) {
            int xMax = (int)Math.sqrt(radiusSq - y * y);
            if (xMax != runX) {
                if (runX >= 0) {
                    context.fill(centerX - runX, centerY + runTop, centerX + runX + 1, centerY + y, packedColor);
                }

                runX = xMax;
                runTop = y;
            }
        }

        if (runX >= 0) {
            context.fill(centerX - runX, centerY + runTop, centerX + runX + 1, centerY + radius + 1, packedColor);
        }
    }

    public static void ring(GuiGraphicsExtractor context, int centerX, int centerY, int outerRadius, int innerRadius, int packedColor) {
        int outerSq = outerRadius * outerRadius;
        int innerSq = innerRadius * innerRadius;
        int runOuter = 0;
        int runInner = 0;
        int runTop = 0;

        for (int y = -outerRadius; y <= outerRadius; y++) {
            int ySq = y * y;
            int xOuter = (int)Math.sqrt(outerSq - ySq);
            int xInner = ySq < innerSq ? (int)Math.sqrt(innerSq - ySq) : 0;
            if (xOuter != runOuter || xInner != runInner) {
                ringRun(context, centerX, centerY, runOuter, runInner, runTop, y, packedColor);
                runOuter = xOuter;
                runInner = xInner;
                runTop = y;
            }
        }

        ringRun(context, centerX, centerY, runOuter, runInner, runTop, outerRadius + 1, packedColor);
    }

    private static void ringRun(GuiGraphicsExtractor context, int centerX, int centerY, int xOuter, int xInner, int top, int bottom, int packedColor) {
        if (xOuter > 0) {
            if (xInner <= 0) {
                context.fill(centerX - xOuter, centerY + top, centerX + xOuter + 1, centerY + bottom, packedColor);
            } else {
                context.fill(centerX - xOuter, centerY + top, centerX - xInner, centerY + bottom, packedColor);
                context.fill(centerX + xInner + 1, centerY + top, centerX + xOuter + 1, centerY + bottom, packedColor);
            }
        }
    }
}
