package bep.hax.util.combat;

import bep.hax.util.RotationUtils;
import java.util.List;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Direction.Axis;
import net.minecraft.util.math.Direction.AxisDirection;
import net.minecraft.util.math.Direction.Type;

public final class PistonPushPlanner {
    private static final double EPSILON = 1.0E-5;
    static final float LOOK_LIMIT = 35.0F;
    private static final double AIM_INSET = 0.05;
    private static final double[] AIM_GRID = new double[]{0.5, 0.2, 0.8};

    private PistonPushPlanner() {
    }

    public static PistonPushPlanner.Plan find(PistonPushPlanner.World world, Box target) {
        PistonPushPlanner.Plan best = null;

        for (BlockPos cursor : BlockPos.iterate(
            MathHelper.floor(target.minX + 1.0E-5),
            MathHelper.floor(target.minY + 1.0E-5),
            MathHelper.floor(target.minZ + 1.0E-5),
            MathHelper.floor(target.maxX - 1.0E-5),
            MathHelper.floor(target.maxY - 1.0E-5),
            MathHelper.floor(target.maxZ - 1.0E-5)
        )) {
            BlockPos head = cursor.toImmutable();
            if (world.headClear(head)) {
                for (Direction direction : Type.HORIZONTAL) {
                    BlockPos piston = head.offset(direction.getOpposite());
                    if (!target.intersects(new Box(piston)) && world.pistonAvailable(piston, direction)) {
                        Box destination = destination(target, head, direction);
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
                                        BlockPos power = piston.offset(side);
                                        Box powerBox = new Box(power);
                                        if (!powerBox.intersects(target.union(destination))
                                            && !powerBox.intersects(new Box(head))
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

    public static Box destination(Box target, BlockPos head, Direction direction) {
        if (direction.getAxis() != Axis.Y && target.intersects(new Box(head))) {
            double distance = switch (direction) {
                case EAST -> head.getX() + 1 - target.minX;
                case WEST -> target.maxX - head.getX();
                case SOUTH -> head.getZ() + 1 - target.minZ;
                case NORTH -> target.maxZ - head.getZ();
                default -> 0.0;
            };
            return !(distance <= 1.0E-5) && !(distance > 1.00001)
                ? target.offset(direction.getOffsetX() * (distance + 0.01), 0.0, direction.getOffsetZ() * (distance + 0.01))
                : null;
        } else {
            return null;
        }
    }

    public static boolean stillValid(PistonPushPlanner.World world, PistonPushPlanner.Plan plan, Box target) {
        if (world.headClear(plan.head()) && !target.intersects(new Box(plan.piston()))) {
            Box destination = destination(target, plan.head(), plan.direction());
            return destination != null
                && (plan.power() == null || !new Box(plan.power()).intersects(target.union(destination)))
                && exitClear(world, target, destination, plan.head());
        } else {
            return false;
        }
    }

    private static boolean exitClear(PistonPushPlanner.World world, Box target, Box destination, BlockPos head) {
        Box sweep = target.union(destination).contract(1.0E-5);
        if (!world.clearOfOtherEntities(sweep.union(new Box(head)))) {
            return false;
        } else {
            for (Box obstacle : world.collisions(sweep)) {
                if (obstacle.intersects(destination.contract(1.0E-5)) || obstacle.intersects(sweep) && !obstacle.intersects(target.contract(1.0E-5))) {
                    return false;
                }
            }

            return true;
        }
    }

    public static double progress(Vec3d start, Vec3d current, Direction direction) {
        return (current.x - start.x) * direction.getOffsetX() + (current.z - start.z) * direction.getOffsetZ();
    }

    public static float[] facingLook(Direction facing, float yaw, float pitch) {
        float centre = facing.getOpposite().getPositiveHorizontalDegrees();
        float offset = MathHelper.clamp(MathHelper.wrapDegrees(yaw - centre), -35.0F, 35.0F);
        return new float[]{centre + offset, MathHelper.clamp(pitch, -35.0F, 35.0F)};
    }

    public static PistonPushPlanner.Aim aimedClick(Vec3d eye, BlockPos piston, Direction facing, double range, BlockPos alsoHit) {
        PistonPushPlanner.Aim best = null;
        double bestDistance = Double.MAX_VALUE;

        for (Direction face : Direction.values()) {
            Axis axis = face.getAxis();
            double plane = face.getDirection() == AxisDirection.POSITIVE ? piston.getComponentAlongAxis(axis) + 1 : piston.getComponentAlongAxis(axis);
            double offset = (eye.getComponentAlongAxis(axis) - plane) * face.getDirection().offset();
            if (!(offset <= 0.0)) {
                for (int i = -1; i < AIM_GRID.length * AIM_GRID.length; i++) {
                    Vec3d point = facePoint(eye, piston, face, plane, i);
                    double distance = eye.distanceTo(point);
                    if (!(distance > range - 0.05) && !(distance >= bestDistance)) {
                        float[] look = RotationUtils.getRotationsTo(eye, point);
                        if (!(Math.abs(MathHelper.wrapDegrees(look[0] - facing.getOpposite().getPositiveHorizontalDegrees())) > 35.0F)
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

    private static Vec3d facePoint(Vec3d eye, BlockPos cell, Direction face, double plane, int i) {
        double[] coords = new double[3];
        boolean first = true;

        for (Axis axis : Axis.values()) {
            double min = cell.getComponentAlongAxis(axis);
            if (axis == face.getAxis()) {
                coords[axis.ordinal()] = plane;
            } else if (i < 0) {
                coords[axis.ordinal()] = MathHelper.clamp(eye.getComponentAlongAxis(axis), min + 0.05, min + 1.0 - 0.05);
            } else {
                coords[axis.ordinal()] = min + AIM_GRID[first ? i / AIM_GRID.length : i % AIM_GRID.length];
                first = false;
            }
        }

        return new Vec3d(coords[0], coords[1], coords[2]);
    }

    private static boolean rayEnters(Vec3d eye, float[] look, double range, BlockPos cell) {
        Box box = new Box(cell).contract(0.05);
        if (box.contains(eye)) {
            return true;
        } else {
            Vec3d end = eye.add(Vec3d.fromPolar(look[1], look[0]).multiply(range - 0.05));
            return box.raycast(eye, end).isPresent();
        }
    }

    public static boolean rotationsFace(Direction facing, float sentYaw, float sentPitch, float nextYaw, float nextPitch) {
        return rotationFaces(facing, sentYaw, sentPitch) && rotationFaces(facing, nextYaw, nextPitch);
    }

    private static boolean rotationFaces(Direction facing, float yaw, float pitch) {
        return Float.isFinite(yaw) && Float.isFinite(pitch) && Direction.getFacing(Vec3d.fromPolar(pitch, yaw)).getOpposite() == facing;
    }

    public record Aim(Vec3d point, Direction face, float yaw, float pitch) {
    }

    public record Plan(BlockPos piston, Direction direction, BlockPos power, Box destination, double distance, double score) {
        public BlockPos head() {
            return this.piston.offset(this.direction);
        }

        public PistonPushPlanner.Plan from(Box target) {
            Box exit = PistonPushPlanner.destination(target, this.head(), this.direction);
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

        boolean clearOfOtherEntities(Box box);

        List<Box> collisions(Box box);

        double placementCost(BlockPos pos, Direction direction, BlockPos power);

        double exposure(Box destination, BlockPos piston, BlockPos head, BlockPos power);
    }
}
