package bep.hax.util;

import java.util.stream.StreamSupport;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Function;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.math.MathHelper;

public final class FlightPathClearance {
    public static final double MAX_DISTANCE = 128.0;
    private static final double MAX_BOX_SIZE = 8.0;
    private static final double QUERY_SEGMENT = 4.0;

    private FlightPathClearance() {
    }

    public static boolean isClear(PlayerEntity player, World level, Vec3d displacement) {
        return probe(player, level, displacement) == FlightPathClearance.Corridor.CLEAR;
    }

    public static boolean isClear(PlayerEntity player, World level, Vec3d offset, Vec3d displacement) {
        return player != null
                && level != null
                && player.getWorld() == level
                && validDisplacement(offset)
                && validDisplacement(displacement)
                && validDisplacement(offset.add(displacement))
            ? probe(
                    player.getBoundingBox().offset(offset),
                    displacement,
                    query -> StreamSupport.stream(level.getBlockCollisions(player, query).spliterator(), false).toList(),
                    level.getChunkManager()::isChunkLoaded
                )
                == FlightPathClearance.Corridor.CLEAR
            : false;
    }

    public static FlightPathClearance.Corridor probe(PlayerEntity player, World level, Vec3d displacement) {
        return player != null && level != null && player.getWorld() == level
            ? probe(player.getBoundingBox(), displacement, query -> StreamSupport.stream(level.getBlockCollisions(player, query).spliterator(), false).toList(), level.getChunkManager()::isChunkLoaded)
            : FlightPathClearance.Corridor.UNKNOWN;
    }

    static FlightPathClearance.Corridor probe(
        Box box, Vec3d displacement, Function<Box, List<VoxelShape>> colliders, BiPredicate<Integer, Integer> loaded
    ) {
        if (validBox(box) && validDisplacement(displacement)) {
            int count = Math.max(
                1,
                (int)Math.ceil(
                    Math.max(Math.abs(displacement.y), Math.max(Math.abs(displacement.x), Math.abs(displacement.z))) / 4.0
                )
            );
            Vec3d previous = Vec3d.ZERO;

            for (int i = 1; i <= count; i++) {
                Vec3d next = i == count ? displacement : displacement.multiply((double)i / count);
                Vec3d step = next.subtract(previous);
                Box start = box.offset(previous);
                List<VoxelShape> shapes = colliders.apply(start.stretch(step));
                if (shapes == null || !validBox(start) || !validDisplacement(step)) {
                    return FlightPathClearance.Corridor.UNKNOWN;
                }

                if (!isClear(start, shapes, step)) {
                    return FlightPathClearance.Corridor.BLOCKED;
                }

                previous = next;
            }

            return chunksLoaded(box.stretch(displacement), loaded) ? FlightPathClearance.Corridor.CLEAR : FlightPathClearance.Corridor.UNKNOWN;
        } else {
            return FlightPathClearance.Corridor.UNKNOWN;
        }
    }

    public static boolean isClear(Box box, List<VoxelShape> colliders, Vec3d displacement) {
        if (validBox(box) && validDisplacement(displacement) && colliders != null) {
            for (VoxelShape collider : colliders) {
                if (collider == null) {
                    return false;
                }

                for (Box obstacle : collider.getBoundingBoxes()) {
                    if (overlapsDuringSweep(box, obstacle, displacement)) {
                        return false;
                    }
                }
            }

            return true;
        } else {
            return false;
        }
    }

    private static boolean overlapsDuringSweep(Box box, Box obstacle, Vec3d displacement) {
        double enter = 0.0;
        double exit = 1.0;

        for (int axis = 0; axis < 3; axis++) {
            double low = axis == 0 ? box.minX : (axis == 1 ? box.minY : box.minZ);
            double high = axis == 0 ? box.maxX : (axis == 1 ? box.maxY : box.maxZ);
            double obstacleLow = axis == 0 ? obstacle.minX : (axis == 1 ? obstacle.minY : obstacle.minZ);
            double obstacleHigh = axis == 0 ? obstacle.maxX : (axis == 1 ? obstacle.maxY : obstacle.maxZ);
            double delta = axis == 0 ? displacement.x : (axis == 1 ? displacement.y : displacement.z);
            if (delta == 0.0) {
                if (high <= obstacleLow || low >= obstacleHigh) {
                    return false;
                }
            } else {
                double first = (obstacleLow - high) / delta;
                double last = (obstacleHigh - low) / delta;
                enter = Math.max(enter, Math.min(first, last));
                exit = Math.min(exit, Math.max(first, last));
                if (enter >= exit) {
                    return false;
                }
            }
        }

        return enter < exit;
    }

    static boolean chunksLoaded(Box swept, BiPredicate<Integer, Integer> loaded) {
        if (swept != null && loaded != null && finite(swept) && !(swept.getLengthX() > 136.0) && !(swept.getLengthZ() > 136.0)) {
            int minX = MathHelper.floor(swept.minX - 1.0E-7) - 1 >> 4;
            int maxX = MathHelper.floor(swept.maxX + 1.0E-7) + 1 >> 4;
            int minZ = MathHelper.floor(swept.minZ - 1.0E-7) - 1 >> 4;
            int maxZ = MathHelper.floor(swept.maxZ + 1.0E-7) + 1 >> 4;

            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (!loaded.test(x, z)) {
                        return false;
                    }
                }
            }

            return true;
        } else {
            return false;
        }
    }

    private static boolean validDisplacement(Vec3d delta) {
        return delta != null
            && Double.isFinite(delta.x)
            && Double.isFinite(delta.y)
            && Double.isFinite(delta.z)
            && delta.horizontalLengthSquared() <= 16384.0
            && Math.abs(delta.y) <= 128.0;
    }

    private static boolean validBox(Box box) {
        return box != null
            && finite(box)
            && box.getLengthX() > 0.0
            && box.getLengthX() <= 8.0
            && box.getLengthY() > 0.0
            && box.getLengthY() <= 8.0
            && box.getLengthZ() > 0.0
            && box.getLengthZ() <= 8.0;
    }

    private static boolean finite(Box box) {
        return Double.isFinite(box.minX)
            && Double.isFinite(box.minY)
            && Double.isFinite(box.minZ)
            && Double.isFinite(box.maxX)
            && Double.isFinite(box.maxY)
            && Double.isFinite(box.maxZ)
            && Math.abs(box.minX) <= 3.2E7
            && Math.abs(box.maxX) <= 3.2E7
            && Math.abs(box.minZ) <= 3.2E7
            && Math.abs(box.maxZ) <= 3.2E7;
    }

    public static enum Corridor {
        CLEAR,
        BLOCKED,
        UNKNOWN;

        private Corridor() {
        }
    }
}
