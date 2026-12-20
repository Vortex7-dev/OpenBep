package bep.hax.util;

import java.util.function.UnaryOperator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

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

    public static double separation(AABB our, AABB other) {
        double gx = Math.max(other.minX - our.maxX, our.minX - other.maxX);
        double gy = Math.max(other.minY - our.maxY, our.minY - other.maxY);
        double gz = Math.max(other.minZ - our.maxZ, our.minZ - other.maxZ);
        return Math.max(gx, Math.max(gy, gz));
    }

    public static boolean contact(AABB vehicle, AABB entity) {
        return GrimContactGeometry.hardIntersection(vehicle.inflate(1.0), entity);
    }

    public static AABB box(Vec3 predicted) {
        return new AABB(
            Math.min(predicted.x, 0.0) - 0.1,
            Math.min(predicted.y, 0.0) - 0.1,
            Math.min(predicted.z, 0.0) - 0.1,
            Math.max(predicted.x, 0.0) + 0.1,
            Math.max(predicted.y, 0.0) + 0.1,
            Math.max(predicted.z, 0.0) + 0.1
        );
    }

    public static Vec3 nearest(AABB box, Vec3 move) {
        return new Vec3(
            Math.clamp(move.x, box.minX, box.maxX),
            Math.clamp(move.y, box.minY, box.maxY),
            Math.clamp(move.z, box.minZ, box.maxZ)
        );
    }

    public static double offset(Vec3 predicted, Vec3 move) {
        return nearest(box(predicted), move).distanceTo(move);
    }

    public static Vec3 limit(Vec3 want, Vec3 predicted) {
        Vec3 inside = nearest(box(predicted), want);
        double over = inside.distanceTo(want);
        return over <= 1.0 ? want : inside.add(want.subtract(inside).scale(1.0 / over));
    }

    public static Vec3 probe(Vec3 cut) {
        return new Vec3(
            cut.x + Math.signum(cut.x) * 1.0E-7,
            cut.y + Math.signum(cut.y) * 1.0E-7,
            cut.z + Math.signum(cut.z) * 1.0E-7
        );
    }

    public static Vec3 judged(Vec3 cut, Vec3 probe, Vec3 collided) {
        return new Vec3(
            collided.x == probe.x ? cut.x : collided.x,
            collided.y == probe.y ? cut.y : collided.y,
            collided.z == probe.z ? cut.z : collided.z
        );
    }

    public static Vec3 carried(Vec3 cut, Vec3 probe, Vec3 collided) {
        return new Vec3(
            Math.abs(collided.x - probe.x) < 1.0E-5 ? cut.x : 0.0,
            collided.y == probe.y ? cut.y : 0.0,
            Math.abs(collided.z - probe.z) < 1.0E-5 ? cut.z : 0.0
        );
    }

    public static GrimPigStack.Plan plan(Vec3 want, Vec3 predicted, UnaryOperator<Vec3> collide) {
        AABB box = box(predicted);
        Vec3 move = limit(want, predicted);

        for (int pulls = 0; pulls <= 3; pulls++) {
            Vec3 real = collide.apply(move);
            Vec3 cut = nearest(box, real);
            Vec3 probe = probe(cut);
            Vec3 collided = collide.apply(probe);
            Vec3 judged = judged(cut, probe, collided);
            double over = judged.distanceTo(real);
            if (over <= 1.000000001) {
                return new GrimPigStack.Plan(move, carried(cut, probe, collided));
            }

            move = judged.add(real.subtract(judged).scale(1.0 / over));
        }

        return null;
    }

    public record Plan(Vec3 move, Vec3 carried) {
    }
}
