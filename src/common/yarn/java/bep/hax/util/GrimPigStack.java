package bep.hax.util;

import java.util.function.UnaryOperator;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

public final class GrimPigStack {
    public static final double SLACK = 0.1;
    public static final double FORGIVEN = 1.2;
    public static final double REACH = 1.0;
    public static final int ARM_TICKS = 5;
    public static final double EPSILON = 1.0E-7;

    private GrimPigStack() {
    }

    public static boolean pushable(boolean living, boolean boat, boolean minecart, boolean armorStandBatOrParrot) {
        return !armorStandBatOrParrot && (living || boat || minecart);
    }

    public static boolean arms(boolean ridingBoat, boolean pushable, boolean sameRoot, boolean directPassenger) {
        return ridingBoat && pushable && sameRoot && !directPassenger;
    }

    public static double separation(Box our, Box other) {
        double gx = Math.max(other.minX - our.maxX, our.minX - other.maxX);
        double gy = Math.max(other.minY - our.maxY, our.minY - other.maxY);
        double gz = Math.max(other.minZ - our.maxZ, our.minZ - other.maxZ);
        return Math.max(gx, Math.max(gy, gz));
    }

    public static boolean contact(Box vehicle, Box entity) {
        return GrimContactGeometry.hardIntersection(vehicle.expand(1.0), entity);
    }

    public static Box box(Vec3d predicted) {
        return new Box(
            Math.min(predicted.x, 0.0) - 0.1,
            Math.min(predicted.y, 0.0) - 0.1,
            Math.min(predicted.z, 0.0) - 0.1,
            Math.max(predicted.x, 0.0) + 0.1,
            Math.max(predicted.y, 0.0) + 0.1,
            Math.max(predicted.z, 0.0) + 0.1
        );
    }

    public static Vec3d nearest(Box box, Vec3d move) {
        return new Vec3d(
            Math.clamp(move.x, box.minX, box.maxX),
            Math.clamp(move.y, box.minY, box.maxY),
            Math.clamp(move.z, box.minZ, box.maxZ)
        );
    }

    public static double offset(Vec3d predicted, Vec3d move) {
        return nearest(box(predicted), move).distanceTo(move);
    }

    public static Vec3d limit(Vec3d want, Vec3d predicted) {
        Vec3d inside = nearest(box(predicted), want);
        double over = inside.distanceTo(want);
        return over <= 1.0 ? want : inside.add(want.subtract(inside).multiply(1.0 / over));
    }

    public static Vec3d probe(Vec3d cut) {
        return new Vec3d(
            cut.x + Math.signum(cut.x) * 1.0E-7,
            cut.y + Math.signum(cut.y) * 1.0E-7,
            cut.z + Math.signum(cut.z) * 1.0E-7
        );
    }

    public static Vec3d judged(Vec3d cut, Vec3d probe, Vec3d collided) {
        return new Vec3d(
            collided.x == probe.x ? cut.x : collided.x,
            collided.y == probe.y ? cut.y : collided.y,
            collided.z == probe.z ? cut.z : collided.z
        );
    }

    public static Vec3d carried(Vec3d cut, Vec3d probe, Vec3d collided) {
        return new Vec3d(
            Math.abs(collided.x - probe.x) < 1.0E-5 ? cut.x : 0.0,
            collided.y == probe.y ? cut.y : 0.0,
            Math.abs(collided.z - probe.z) < 1.0E-5 ? cut.z : 0.0
        );
    }

    public static GrimPigStack.Plan plan(Vec3d want, Vec3d predicted, UnaryOperator<Vec3d> collide) {
        Box box = box(predicted);
        Vec3d move = limit(want, predicted);

        for (int pulls = 0; pulls <= 3; pulls++) {
            Vec3d real = collide.apply(move);
            Vec3d cut = nearest(box, real);
            Vec3d probe = probe(cut);
            Vec3d collided = collide.apply(probe);
            Vec3d judged = judged(cut, probe, collided);
            double over = judged.distanceTo(real);
            if (over <= 1.000000001) {
                return new GrimPigStack.Plan(move, carried(cut, probe, collided));
            }

            move = judged.add(real.subtract(judged).multiply(1.0 / over));
        }

        return null;
    }

    public record Plan(Vec3d move, Vec3d carried) {
    }
}
