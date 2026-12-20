package bep.hax.util;

import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.MathHelper;

public final class RideWindow {
    public static final double GRIM_FIREWORK_LIMIT = 1.7;
    public static final double FREE = 90.0;

    private RideWindow() {
    }

    public static Vec3d ride(
        Vec3d start,
        Vec3d look,
        Vec3d lastLook,
        float pitch,
        double gravity,
        double threshold,
        double anti,
        double yawAlignDeg,
        double pitchAlignDeg,
        double cap
    ) {
        return ride(start, look, lastLook, pitch, gravity, threshold, anti, yawAlignDeg, pitchAlignDeg, cap, false);
    }

    public static Vec3d rideAligned(
        Vec3d start,
        Vec3d look,
        Vec3d lastLook,
        float pitch,
        double gravity,
        double threshold,
        double anti,
        double yawAlignDeg,
        double pitchAlignDeg,
        double cap
    ) {
        return ride(start, look, lastLook, pitch, gravity, threshold, anti, yawAlignDeg, pitchAlignDeg, cap, true);
    }

    private static Vec3d ride(
        Vec3d start,
        Vec3d look,
        Vec3d lastLook,
        float pitch,
        double gravity,
        double threshold,
        double anti,
        double yawAlignDeg,
        double pitchAlignDeg,
        double cap,
        boolean aligned
    ) {
        if (Double.isFinite(cap) && !(cap <= 0.0)) {
            double[] box = axisBox(look, lastLook, threshold, anti);
            Vec3d predicted = predictGliding(start, look, pitch, gravity);
            double[] w = new double[]{
                predicted.x + Math.min(0.0, box[0] - start.x),
                predicted.y + Math.min(0.0, box[1] - start.y),
                predicted.z + Math.min(0.0, box[2] - start.z),
                predicted.x + Math.max(0.0, box[3] - start.x),
                predicted.y + Math.max(0.0, box[4] - start.y),
                predicted.z + Math.max(0.0, box[5] - start.z)
            };
            Vec3d heading = heading(look, predicted, w, yawAlignDeg, pitchAlignDeg, anti);
            if (aligned) {
                return intersectRay(heading, w, cap);
            } else {
                double reach = reach(heading, w, anti);
                if (reach <= 1.0E-9) {
                    return null;
                } else {
                    Vec3d ride = heading.multiply(Math.min(reach, cap / heading.length()));
                    Vec3d clamped = new Vec3d(
                        MathHelper.clamp(ride.x, w[0], w[3]),
                        MathHelper.clamp(ride.y, w[1], w[4]),
                        MathHelper.clamp(ride.z, w[2], w[5])
                    );
                    return clamped.lengthSquared() <= cap * cap * 1.000000000001 ? clamped : null;
                }
            }
        } else {
            return null;
        }
    }

    private static Vec3d intersectRay(Vec3d direction, double[] window, double cap) {
        double enter = 0.0;
        double exit = cap / direction.length();

        for (int axis = 0; axis < 3; axis++) {
            double d = axis == 0 ? direction.x : (axis == 1 ? direction.y : direction.z);
            double lo = window[axis];
            double hi = window[axis + 3];
            if (Math.abs(d) < 1.0E-12) {
                if (lo > 0.0 || hi < 0.0) {
                    return null;
                }
            } else {
                double first = lo / d;
                double last = hi / d;
                enter = Math.max(enter, Math.min(first, last));
                exit = Math.min(exit, Math.max(first, last));
            }

            if (enter > exit) {
                return null;
            }
        }

        return Double.isFinite(exit) && exit > 1.0E-9 ? direction.multiply(exit) : null;
    }

    private static Vec3d heading(Vec3d look, Vec3d predicted, double[] w, double yawAlignDeg, double pitchAlignDeg, double anti) {
        if (yawAlignDeg <= 1.0E-6 && pitchAlignDeg <= 1.0E-6) {
            return look;
        } else {
            boolean vertical = look.horizontalLength() < anti;
            Vec3d corner = new Vec3d(
                axisEdge(look.x, predicted.x, w[0], w[3], anti, vertical),
                axisEdge(look.y, 0.0, w[1], w[4], anti, true),
                axisEdge(look.z, predicted.z, w[2], w[5], anti, vertical)
            );
            if (corner.lengthSquared() <= 1.0E-18) {
                return look;
            } else {
                double lookYaw = Math.toDegrees(Math.atan2(-look.x, look.z));
                double lookPitch = Math.toDegrees(-Math.atan2(look.y, look.horizontalLength()));
                double cornerYaw = corner.horizontalLength() <= 1.0E-9 ? lookYaw : Math.toDegrees(Math.atan2(-corner.x, corner.z));
                double cornerPitch = Math.toDegrees(-Math.atan2(corner.y, corner.horizontalLength()));
                double yaw = lookYaw + MathHelper.clamp(MathHelper.wrapDegrees(cornerYaw - lookYaw), -yawAlignDeg, yawAlignDeg);
                double pitch = lookPitch + MathHelper.clamp(cornerPitch - lookPitch, -pitchAlignDeg, pitchAlignDeg);
                return Vec3d.fromPolar((float)pitch, (float)yaw);
            }
        }
    }

    private static double reach(Vec3d dir, double[] w, double anti) {
        double reach = Double.MAX_VALUE;
        reach = Math.min(reach, axisReach(dir.x, w[0], w[3], anti));
        reach = Math.min(reach, axisReach(dir.y, w[1], w[4], anti));
        reach = Math.min(reach, axisReach(dir.z, w[2], w[5], anti));
        return reach == Double.MAX_VALUE ? 0.0 : Math.max(0.0, reach);
    }

    private static double axisReach(double dir, double lo, double hi, double anti) {
        if (dir > anti) {
            return hi <= 0.0 ? 0.0 : hi / dir;
        } else if (dir < -anti) {
            return lo >= 0.0 ? 0.0 : lo / dir;
        } else {
            return Double.MAX_VALUE;
        }
    }

    private static double axisEdge(double dir, double keep, double lo, double hi, double anti, boolean holdZero) {
        if (dir > anti) {
            return hi;
        } else {
            return dir < -anti ? lo : MathHelper.clamp(holdZero ? 0.0 : keep, lo, hi);
        }
    }

    private static double[] axisBox(Vec3d look, Vec3d lastLook, double threshold, double a) {
        double minX = Math.min(-a, look.x) + Math.min(-a, lastLook.x);
        double minY = Math.min(-a, look.y) + Math.min(-a, lastLook.y);
        double minZ = Math.min(-a, look.z) + Math.min(-a, lastLook.z);
        double maxX = Math.max(a, look.x) + Math.max(a, lastLook.x);
        double maxY = Math.max(a, look.y) + Math.max(a, lastLook.y);
        double maxZ = Math.max(a, look.z) + Math.max(a, lastLook.z);
        return new double[]{
            Math.max(-threshold, minX * threshold),
            Math.max(-threshold, minY * threshold),
            Math.max(-threshold, minZ * threshold),
            Math.min(threshold, maxX * threshold),
            Math.min(threshold, maxY * threshold),
            Math.min(threshold, maxZ * threshold)
        };
    }

    public static Vec3d predictGliding(Vec3d old, Vec3d look, float pitchDeg, double gravity) {
        float pitchRad = pitchDeg * (float) (Math.PI / 180.0);
        double horizSqrt = Math.sqrt(look.x * look.x + look.z * look.z);
        double horizLen = old.horizontalLength();
        double vertCos = Math.cos(pitchRad);
        vertCos = vertCos * vertCos * Math.min(1.0, look.length() / 0.4);
        Vec3d v = old.add(0.0, gravity * (-1.0 + vertCos * 0.75), 0.0);
        if (v.y < 0.0 && horizSqrt > 0.0) {
            double d = v.y * -0.1 * vertCos;
            v = v.add(look.x * d / horizSqrt, d, look.z * d / horizSqrt);
        }

        if (pitchRad < 0.0F && horizSqrt > 0.0) {
            double d = horizLen * -MathHelper.sin(pitchRad) * 0.04;
            v = v.add(-look.x * d / horizSqrt, d * 3.2, -look.z * d / horizSqrt);
        }

        if (horizSqrt > 0.0) {
            v = v.add((look.x / horizSqrt * horizLen - v.x) * 0.1, 0.0, (look.z / horizSqrt * horizLen - v.z) * 0.1);
        }

        return v.multiply(0.99F, 0.98F, 0.99F);
    }

    public static Vec3d vanillaGlide(Vec3d v, Vec3d look, float pitch, double gravity) {
        Vec3d pushed = v.add(
            look.x * 0.1 + (look.x * 1.5 - v.x) * 0.5,
            look.y * 0.1 + (look.y * 1.5 - v.y) * 0.5,
            look.z * 0.1 + (look.z * 1.5 - v.z) * 0.5
        );
        return predictGliding(pushed, look, pitch, gravity);
    }
}
