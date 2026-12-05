package bep.hax.util;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.renderer.Renderer3D;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3fc;

public final class TracerRenderer {
    public static final double NEAR = 0.05;
    public static final int MAX_SEGMENTS = 24;
    private static final double ORIGIN_DEPTH = 64.0;
    private static final double MIN_WIDTH = 1.25;
    private static final double EPSILON = 1.0E-9;
    private static final double DEFAULT_FOV = 70.0;
    private static final Color START = new Color();
    private static final Color END = new Color();

    private TracerRenderer() {
    }

    public static double pixelScale() {
        double cot = Math.sqrt(
            meteordevelopment.meteorclient.utils.render.RenderUtils.projection.m01() * meteordevelopment.meteorclient.utils.render.RenderUtils.projection.m01()
                + meteordevelopment.meteorclient.utils.render.RenderUtils.projection.m11()
                    * meteordevelopment.meteorclient.utils.render.RenderUtils.projection.m11()
                + meteordevelopment.meteorclient.utils.render.RenderUtils.projection.m21()
                    * meteordevelopment.meteorclient.utils.render.RenderUtils.projection.m21()
        );
        if (!(cot > 0.0)) {
            cot = 1.0 / Math.tan(Math.toRadians(70.0) * 0.5);
        }

        return MeteorClient.mc.getWindow().getFramebufferHeight() / 2.0 * cot;
    }

    public static double guiScale() {
        double scale = MeteorClient.mc.getWindow().getScaleFactor();
        return scale > 0.0 ? scale : 1.0;
    }

    public static double viewDepth(double x, double y, double z) {
        Vec3d cam = MeteorClient.mc.gameRenderer.getCamera().getCameraPos();
        Vector3fc fwd = MeteorClient.mc.gameRenderer.getCamera().getHorizontalPlane();
        return (x - cam.x) * fwd.x() + (y - cam.y) * fwd.y() + (z - cam.z) * fwd.z();
    }

    public static boolean isBehindCamera(double x, double y, double z) {
        return viewDepth(x, y, z) <= 0.05;
    }

    public static void segment(
        Renderer3D renderer, double ax, double ay, double az, double bx, double by, double bz, Color startColor, Color endColor, double widthPx
    ) {
        Vec3d cam = MeteorClient.mc.gameRenderer.getCamera().getCameraPos();
        Vector3fc fwd = MeteorClient.mc.gameRenderer.getCamera().getHorizontalPlane();
        double depthA = (ax - cam.x) * fwd.x() + (ay - cam.y) * fwd.y() + (az - cam.z) * fwd.z();
        double depthB = (bx - cam.x) * fwd.x() + (by - cam.y) * fwd.y() + (bz - cam.z) * fwd.z();
        if (!(depthA < 0.05) || !(depthB < 0.05)) {
            double dx = bx - ax;
            double dy = by - ay;
            double dz = bz - az;
            double mx = (ax + bx) * 0.5 - cam.x;
            double my = (ay + by) * 0.5 - cam.y;
            double mz = (az + bz) * 0.5 - cam.z;
            double nx = dy * mz - dz * my;
            double ny = dz * mx - dx * mz;
            double nz = dx * my - dy * mx;
            double normal = Math.sqrt(nx * nx + ny * ny + nz * nz);
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double m = Math.sqrt(mx * mx + my * my + mz * mz);
            if (!(normal <= 1.0E-9 * d * m)) {
                double half = Math.max(widthPx, 1.25) * 0.5 / (pixelScale() * normal);
                double halfA = half * Math.max(depthA, 0.05);
                double halfB = half * Math.max(depthB, 0.05);
                renderer.quad(
                    ax - nx * halfA,
                    ay - ny * halfA,
                    az - nz * halfA,
                    ax + nx * halfA,
                    ay + ny * halfA,
                    az + nz * halfA,
                    bx + nx * halfB,
                    by + ny * halfB,
                    bz + nz * halfB,
                    bx - nx * halfB,
                    by - ny * halfB,
                    bz - nz * halfB,
                    startColor,
                    endColor,
                    endColor,
                    startColor
                );
            }
        }
    }

    public static void tracer(Renderer3D renderer, double tx, double ty, double tz, Color color, double widthPx, double gapPx, int fadeSegments) {
        Vec3d center = meteordevelopment.meteorclient.utils.render.RenderUtils.center;
        if (center != null) {
            Vec3d cam = MeteorClient.mc.gameRenderer.getCamera().getCameraPos();
            Vector3fc fwd = MeteorClient.mc.gameRenderer.getCamera().getHorizontalPlane();
            double ox = center.x - cam.x;
            double oy = center.y - cam.y;
            double oz = center.z - cam.z;
            double originLength = Math.sqrt(ox * ox + oy * oy + oz * oz);
            if (!(originLength <= 0.05)) {
                if (originLength > 64.0) {
                    double pull = 64.0 / originLength;
                    ox *= pull;
                    oy *= pull;
                    oz *= pull;
                }

                double originX = cam.x + ox;
                double originY = cam.y + oy;
                double originZ = cam.z + oz;
                double vx = tx - cam.x;
                double vy = ty - cam.y;
                double vz = tz - cam.z;
                double depth = vx * fwd.x() + vy * fwd.y() + vz * fwd.z();
                double gap = Math.max(gapPx, 0.0);
                int segments = Math.max(1, Math.min(fadeSegments, 24));
                if (!(depth <= 0.05) && (!(gap <= 0.0) || segments != 1)) {
                    double px = vx - fwd.x() * depth;
                    double py = vy - fwd.y() * depth;
                    double pz = vz - fwd.z() * depth;
                    double perp = Math.sqrt(px * px + py * py + pz * pz);
                    double scale = pixelScale();
                    double radius = perp * scale / depth;
                    if (!(radius <= gap)) {
                        double originDepth = Math.max(ox * fwd.x() + oy * fwd.y() + oz * fwd.z(), 0.05);
                        double lateral = scale * perp;
                        double span = depth - originDepth;
                        double sx = tx - originX;
                        double sy = ty - originY;
                        double sz = tz - originZ;
                        double outer = Math.min(radius, screenRadius());
                        if (outer <= gap) {
                            segments = 1;
                        }

                        START.r = END.r = color.r;
                        START.g = END.g = color.g;
                        START.b = END.b = color.b;
                        double from = solve(gap, lateral, span, originDepth);
                        START.a = segments > 1 ? 0 : color.a;

                        for (int i = 1; i <= segments; i++) {
                            double to = i == segments ? 1.0 : solve(gap + (outer - gap) * i / segments, lateral, span, originDepth);
                            END.a = segments > 1 ? (int)((double)color.a * i / segments) : color.a;
                            segment(
                                renderer,
                                originX + sx * from,
                                originY + sy * from,
                                originZ + sz * from,
                                originX + sx * to,
                                originY + sy * to,
                                originZ + sz * to,
                                START,
                                END,
                                widthPx
                            );
                            from = to;
                            START.a = END.a;
                        }
                    }
                } else {
                    segment(renderer, originX, originY, originZ, tx, ty, tz, color, color, widthPx);
                }
            }
        }
    }

    private static double screenRadius() {
        double w = MeteorClient.mc.getWindow().getFramebufferWidth() * 0.5;
        double h = MeteorClient.mc.getWindow().getFramebufferHeight() * 0.5;
        return Math.sqrt(w * w + h * h);
    }

    private static double solve(double radiusPx, double lateral, double span, double originDepth) {
        double denominator = lateral - radiusPx * span;
        if (denominator <= 0.0) {
            return 1.0;
        } else {
            double t = radiusPx * originDepth / denominator;
            return t <= 0.0 ? 0.0 : Math.min(t, 1.0);
        }
    }
}
