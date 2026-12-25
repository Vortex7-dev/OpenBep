package bep.hax.util.combat;

import bep.hax.util.RotationUtils;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.core.Direction.Plane;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class PistonPushPlanner {
    private static final double EPSILON = 1.0E-5;
    static final float LOOK_LIMIT = 35.0F;
    private static final double AIM_INSET = 0.05;
    private static final double[] AIM_GRID = new double[]{0.5, 0.2, 0.8};

    private PistonPushPlanner() {
    }

    public static PistonPushPlanner.Plan find(PistonPushPlanner.World world, AABB target) {
        PistonPushPlanner.Plan best = null;

        for (BlockPos cursor : BlockPos.betweenClosed(
            Mth.floor(target.minX + 1.0E-5),
            Mth.floor(target.minY + 1.0E-5),
            Mth.floor(target.minZ + 1.0E-5),
            Mth.floor(target.maxX - 1.0E-5),
            Mth.floor(target.maxY - 1.0E-5),
            Mth.floor(target.maxZ - 1.0E-5)
        )) {
            BlockPos head = cursor.immutable();
            if (world.headClear(head)) {
                for (Direction direction : Plane.HORIZONTAL) {
                    BlockPos piston = head.relative(direction.getOpposite());
                    if (!target.intersects(new AABB(piston)) && world.pistonAvailable(piston, direction)) {
                        AABB destination = destination(target, head, direction);
                        if (destination != null && exitClear(world, target, destination, head)) {
                            double distance = target.getCenter().distanceTo(destination.getCenter());
                            if (world.powered(piston, direction)) {
                                double pistonCost = world.placementCost(piston, direction, null);
                                if (Double.isFinite(pistonCost)) {
                                    double score = world.exposure(destination, piston, head, null) - pistonCost;
                                    if (best == null || score > best.score()) {
                                        best = new PistonPushPlanner.Plan(piston, direction, null, destination, distance, score);
                                    }
                                }
                            } else {
                                for (Direction side : Direction.values()) {
                                    if (side != direction) {
                                        BlockPos power = piston.relative(side);
                                        AABB powerBox = new AABB(power);
                                        if (!powerBox.intersects(target.minmax(destination))
                                            && !powerBox.intersects(new AABB(head))
                                            && world.powerAvailable(power)) {
                                            double powerCost = world.placementCost(power, null, null);
                                            if (Double.isFinite(powerCost)) {
                                                double pistonCost = world.placementCost(piston, direction, power);
                                                if (Double.isFinite(pistonCost)) {
                                                    double score = world.exposure(destination, piston, head, power) - pistonCost - powerCost;
                                                    if (best == null || score > best.score()) {
                                                        best = new PistonPushPlanner.Plan(piston, direction, power, destination, distance, score);
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        return best;
    }

    public static AABB destination(AABB target, BlockPos head, Direction direction) {
        if (direction.getAxis() != Axis.Y && target.intersects(new AABB(head))) {
            double distance = switch (direction) {
                case EAST -> head.getX() + 1 - target.minX;
                case WEST -> target.maxX - head.getX();
                case SOUTH -> head.getZ() + 1 - target.minZ;
                case NORTH -> target.maxZ - head.getZ();
                default -> 0.0;
            };
            return !(distance <= 1.0E-5) && !(distance > 1.00001)
                ? target.move(direction.getStepX() * (distance + 0.01), 0.0, direction.getStepZ() * (distance + 0.01))
                : null;
        } else {
            return null;
        }
    }

    public static boolean stillValid(PistonPushPlanner.World world, PistonPushPlanner.Plan plan, AABB target) {
        if (world.headClear(plan.head()) && !target.intersects(new AABB(plan.piston()))) {
            AABB destination = destination(target, plan.head(), plan.direction());
            return destination != null
                && (plan.power() == null || !new AABB(plan.power()).intersects(target.minmax(destination)))
                && exitClear(world, target, destination, plan.head());
        } else {
            return false;
        }
    }

    private static boolean exitClear(PistonPushPlanner.World world, AABB target, AABB destination, BlockPos head) {
        AABB sweep = target.minmax(destination).deflate(1.0E-5);
        if (!world.clearOfOtherEntities(sweep.minmax(new AABB(head)))) {
            return false;
        } else {
            for (AABB obstacle : world.collisions(sweep)) {
                if (obstacle.intersects(destination.deflate(1.0E-5)) || obstacle.intersects(sweep) && !obstacle.intersects(target.deflate(1.0E-5))) {
                    return false;
                }
            }

            return true;
        }
    }

    public static double progress(Vec3 start, Vec3 current, Direction direction) {
        return (current.x - start.x) * direction.getStepX() + (current.z - start.z) * direction.getStepZ();
    }

    public static float[] facingLook(Direction facing, float yaw, float pitch) {
        float centre = facing.getOpposite().toYRot();
        float offset = Mth.clamp(Mth.wrapDegrees(yaw - centre), -35.0F, 35.0F);
        return new float[]{centre + offset, Mth.clamp(pitch, -35.0F, 35.0F)};
    }

    public static PistonPushPlanner.Aim aimedClick(Vec3 eye, BlockPos piston, Direction facing, double range, BlockPos alsoHit) {
        PistonPushPlanner.Aim best = null;
        double bestDistance = Double.MAX_VALUE;

        for (Direction face : Direction.values()) {
            Axis axis = face.getAxis();
            double plane = face.getAxisDirection() == AxisDirection.POSITIVE ? piston.get(axis) + 1 : piston.get(axis);
            double offset = (eye.get(axis) - plane) * face.getAxisDirection().getStep();
            if (!(offset <= 0.0)) {
                for (int i = -1; i < AIM_GRID.length * AIM_GRID.length; i++) {
                    Vec3 point = facePoint(eye, piston, face, plane, i);
                    double distance = eye.distanceTo(point);
                    if (!(distance > range - 0.05) && !(distance >= bestDistance)) {
                        float[] look = RotationUtils.getRotationsTo(eye, point);
                        if (!(Math.abs(Mth.wrapDegrees(look[0] - facing.getOpposite().toYRot())) > 35.0F)
                            && !(Math.abs(look[1]) > 35.0F)
                            && (alsoHit == null || rayEnters(eye, look, range, alsoHit))) {
                            best = new PistonPushPlanner.Aim(point, face, look[0], look[1]);
                            bestDistance = distance;
                        }
                    }
                }
            }
        }

        return best;
    }

    private static Vec3 facePoint(Vec3 eye, BlockPos cell, Direction face, double plane, int i) {
        double[] coords = new double[3];
        boolean first = true;

        for (Axis axis : Axis.values()) {
            double min = cell.get(axis);
            if (axis == face.getAxis()) {
                coords[axis.ordinal()] = plane;
            } else if (i < 0) {
                coords[axis.ordinal()] = Mth.clamp(eye.get(axis), min + 0.05, min + 1.0 - 0.05);
            } else {
                coords[axis.ordinal()] = min + AIM_GRID[first ? i / AIM_GRID.length : i % AIM_GRID.length];
                first = false;
            }
        }

        return new Vec3(coords[0], coords[1], coords[2]);
    }

    private static boolean rayEnters(Vec3 eye, float[] look, double range, BlockPos cell) {
        AABB box = new AABB(cell).deflate(0.05);
        if (box.contains(eye)) {
            return true;
        } else {
            Vec3 end = eye.add(Vec3.directionFromRotation(look[1], look[0]).scale(range - 0.05));
            return box.clip(eye, end).isPresent();
        }
    }

    public static boolean rotationsFace(Direction facing, float sentYaw, float sentPitch, float nextYaw, float nextPitch) {
        return rotationFaces(facing, sentYaw, sentPitch) && rotationFaces(facing, nextYaw, nextPitch);
    }

    private static boolean rotationFaces(Direction facing, float yaw, float pitch) {
        return Float.isFinite(yaw) && Float.isFinite(pitch) && Direction.getApproximateNearest(Vec3.directionFromRotation(pitch, yaw)).getOpposite() == facing;
    }

    public record Aim(Vec3 point, Direction face, float yaw, float pitch) {
    }

    public record Plan(BlockPos piston, Direction direction, BlockPos power, AABB destination, double distance, double score) {
        public BlockPos head() {
            return this.piston.relative(this.direction);
        }

        public PistonPushPlanner.Plan from(AABB target) {
            AABB exit = PistonPushPlanner.destination(target, this.head(), this.direction);
            return exit == null
                ? this
                : new PistonPushPlanner.Plan(this.piston, this.direction, this.power, exit, target.getCenter().distanceTo(exit.getCenter()), this.score);
        }
    }

    public interface World {
        boolean headClear(BlockPos head);

        boolean pistonAvailable(BlockPos piston, Direction direction);

        boolean powered(BlockPos piston, Direction direction);

        boolean powerAvailable(BlockPos power);

        boolean clearOfOtherEntities(AABB box);

        List<AABB> collisions(AABB box);

        double placementCost(BlockPos pos, Direction direction, BlockPos power);

        double exposure(AABB destination, BlockPos piston, BlockPos head, BlockPos power);
    }
}
