package bep.hax.util;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Function;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class FlightPathClearance {
    public static final double MAX_DISTANCE = 128.0;
    private static final double MAX_BOX_SIZE = 8.0;
    private static final double QUERY_SEGMENT = 4.0;

    private FlightPathClearance() {
    }

    public static boolean isClear(Player player, Level level, Vec3 displacement) {
        return probe(player, level, displacement) == FlightPathClearance.Corridor.CLEAR;
    }

    public static boolean isClear(Player player, Level level, Vec3 offset, Vec3 displacement) {
        return player != null
                && level != null
                && player.level() == level
                && validDisplacement(offset)
                && validDisplacement(displacement)
                && validDisplacement(offset.add(displacement))
            ? probe(
                    player.getBoundingBox().move(offset),
                    displacement,
                    query -> Entity.collectAllColliders(player, level, query),
                    level.getChunkSource()::hasChunk
                )
                == FlightPathClearance.Corridor.CLEAR
            : false;
    }

    public static FlightPathClearance.Corridor probe(Player player, Level level, Vec3 displacement) {
        return player != null && level != null && player.level() == level
            ? probe(player.getBoundingBox(), displacement, query -> Entity.collectAllColliders(player, level, query), level.getChunkSource()::hasChunk)
            : FlightPathClearance.Corridor.UNKNOWN;
    }

    static FlightPathClearance.Corridor probe(
        AABB box, Vec3 displacement, Function<AABB, List<VoxelShape>> colliders, BiPredicate<Integer, Integer> loaded
    ) {
        if (validBox(box) && validDisplacement(displacement)) {
            int count = Math.max(
                1,
                (int)Math.ceil(
                    Math.max(Math.abs(displacement.y), Math.max(Math.abs(displacement.x), Math.abs(displacement.z))) / 4.0
                )
            );
            Vec3 previous = Vec3.ZERO;

            for (int i = 1; i <= count; i++) {
                Vec3 next = i == count ? displacement : displacement.scale((double)i / count);
                Vec3 step = next.subtract(previous);
                AABB start = box.move(previous);
                List<VoxelShape> shapes = colliders.apply(start.expandTowards(step));
                if (shapes == null || !validBox(start) || !validDisplacement(step)) {
                    return FlightPathClearance.Corridor.UNKNOWN;
                }

                if (!isClear(start, shapes, step)) {
                    return FlightPathClearance.Corridor.BLOCKED;
                }

                previous = next;
            }

            return chunksLoaded(box.expandTowards(displacement), loaded) ? FlightPathClearance.Corridor.CLEAR : FlightPathClearance.Corridor.UNKNOWN;
        } else {
            return FlightPathClearance.Corridor.UNKNOWN;
        }
    }

    public static boolean isClear(AABB box, List<VoxelShape> colliders, Vec3 displacement) {
        if (validBox(box) && validDisplacement(displacement) && colliders != null) {
            for (VoxelShape collider : colliders) {
                if (collider == null) {
                    return false;
                }

                for (AABB obstacle : collider.toAabbs()) {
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

    private static boolean overlapsDuringSweep(AABB box, AABB obstacle, Vec3 displacement) {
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

    static boolean chunksLoaded(AABB swept, BiPredicate<Integer, Integer> loaded) {
        if (swept != null && loaded != null && finite(swept) && !(swept.getXsize() > 136.0) && !(swept.getZsize() > 136.0)) {
            int minX = Mth.floor(swept.minX - 1.0E-7) - 1 >> 4;
            int maxX = Mth.floor(swept.maxX + 1.0E-7) + 1 >> 4;
            int minZ = Mth.floor(swept.minZ - 1.0E-7) - 1 >> 4;
            int maxZ = Mth.floor(swept.maxZ + 1.0E-7) + 1 >> 4;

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

    private static boolean validDisplacement(Vec3 delta) {
        return delta != null
            && Double.isFinite(delta.x)
            && Double.isFinite(delta.y)
            && Double.isFinite(delta.z)
            && delta.horizontalDistanceSqr() <= 16384.0
            && Math.abs(delta.y) <= 128.0;
    }

    private static boolean validBox(AABB box) {
        return box != null
            && finite(box)
            && box.getXsize() > 0.0
            && box.getXsize() <= 8.0
            && box.getYsize() > 0.0
            && box.getYsize() <= 8.0
            && box.getZsize() > 0.0
            && box.getZsize() <= 8.0;
    }

    private static boolean finite(AABB box) {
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
