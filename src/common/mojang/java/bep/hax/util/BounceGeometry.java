package bep.hax.util;

import java.util.List;
import java.util.Objects;
import net.minecraft.core.Direction.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class BounceGeometry {
    public static final double MAX_HORIZON = 64.0;

    private BounceGeometry() {
    }

    public static BounceGeometry.Clearance measure(Player player, Level level, double horizon) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(level, "level");
        if (!validHorizon(horizon)) {
            return unsupported(horizon, "unsupported-clearance-horizon");
        } else if (player.level() != level) {
            return unsupported(horizon, "player-world-mismatch");
        } else {
            AABB box = player.getDimensions(Pose.FALL_FLYING).makeBoundingBox(player.position());
            if (!validBox(box)) {
                return unsupported(horizon, "invalid-fall-flying-dimensions");
            } else {
                AABB swept = box.expandTowards(0.0, horizon, 0.0);
                int minChunkX = Mth.floor(swept.minX - 1.0E-7) - 1 >> 4;
                int maxChunkX = Mth.floor(swept.maxX + 1.0E-7) + 1 >> 4;
                int minChunkZ = Mth.floor(swept.minZ - 1.0E-7) - 1 >> 4;
                int maxChunkZ = Mth.floor(swept.maxZ + 1.0E-7) + 1 >> 4;

                for (int x = minChunkX; x <= maxChunkX; x++) {
                    for (int z = minChunkZ; z <= maxChunkZ; z++) {
                        if (!level.getChunkSource().hasChunk(x, z)) {
                            return unsupported(horizon, "unloaded-collision-chunks");
                        }
                    }
                }

                return clipUp(box, Entity.collectAllColliders(player, level, swept), horizon);
            }
        }
    }

    public static BounceGeometry.Clearance clipUp(AABB box, List<VoxelShape> colliders, double horizon) {
        Objects.requireNonNull(box, "box");
        Objects.requireNonNull(colliders, "colliders");
        if (!validHorizon(horizon)) {
            return unsupported(horizon, "unsupported-clearance-horizon");
        } else if (!validBox(box)) {
            return unsupported(horizon, "invalid-fall-flying-dimensions");
        } else {
            VoxelShape initial = Shapes.create(box);

            for (VoxelShape collider : colliders) {
                if (Shapes.joinIsNotEmpty(initial, collider, BooleanOp.AND)) {
                    return unsupported(horizon, "initial-collision-overlap");
                }
            }

            double clipped = Shapes.collide(Axis.Y, box, colliders, horizon);
            if (!Double.isFinite(clipped)) {
                return unsupported(horizon, "nonfinite-clearance-result");
            } else {
                double rise = Math.max(0.0, Math.min(horizon, clipped));
                return new BounceGeometry.Clearance(rise, horizon, rise < horizon, null);
            }
        }
    }

    private static BounceGeometry.Clearance unsupported(double horizon, String reason) {
        return new BounceGeometry.Clearance(Double.NaN, horizon, false, reason);
    }

    private static boolean validHorizon(double horizon) {
        return Double.isFinite(horizon) && horizon > 0.0 && horizon <= 64.0;
    }

    private static boolean validBox(AABB box) {
        return Double.isFinite(box.minX)
            && Double.isFinite(box.minY)
            && Double.isFinite(box.minZ)
            && Double.isFinite(box.maxX)
            && Double.isFinite(box.maxY)
            && Double.isFinite(box.maxZ)
            && box.maxX > box.minX
            && box.maxY > box.minY
            && box.maxZ > box.minZ;
    }

    public record Clearance(double rise, double horizon, boolean clipped, String unsupportedReason) {
        public boolean supported() {
            return this.unsupportedReason == null;
        }

        public boolean reachesHorizon() {
            return this.supported() && !this.clipped;
        }
    }
}
