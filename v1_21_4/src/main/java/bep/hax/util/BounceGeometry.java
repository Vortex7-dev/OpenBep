package bep.hax.util;

import java.util.stream.StreamSupport;
import java.util.List;
import java.util.Objects;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;
import net.minecraft.util.math.Box;
import net.minecraft.util.function.BooleanBiFunction;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.math.MathHelper;
import net.minecraft.entity.EntityPose;
import net.minecraft.util.math.Direction.Axis;

public final class BounceGeometry {
    public static final double MAX_HORIZON = 64.0;

    private BounceGeometry() {
    }

    public static BounceGeometry.Clearance measure(PlayerEntity player, World level, double horizon) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(level, "level");
        if (!validHorizon(horizon)) {
            return unsupported(horizon, "unsupported-clearance-horizon");
        } else if (player.getWorld() != level) {
            return unsupported(horizon, "player-world-mismatch");
        } else {
            Box box = player.getDimensions(EntityPose.GLIDING).getBoxAt(player.getPos());
            if (!validBox(box)) {
                return unsupported(horizon, "invalid-fall-flying-dimensions");
            } else {
                Box swept = box.stretch(0.0, horizon, 0.0);
                int minChunkX = MathHelper.floor(swept.minX - 1.0E-7) - 1 >> 4;
                int maxChunkX = MathHelper.floor(swept.maxX + 1.0E-7) + 1 >> 4;
                int minChunkZ = MathHelper.floor(swept.minZ - 1.0E-7) - 1 >> 4;
                int maxChunkZ = MathHelper.floor(swept.maxZ + 1.0E-7) + 1 >> 4;

                for (int x = minChunkX; x <= maxChunkX; x++) {
                    for (int z = minChunkZ; z <= maxChunkZ; z++) {
                        if (!level.getChunkManager().isChunkLoaded(x, z)) {
                            return unsupported(horizon, "unloaded-collision-chunks");
                        }
                    }
                }

                return clipUp(box, StreamSupport.stream(level.getBlockCollisions(player, swept).spliterator(), false).toList(), horizon);
            }
        }
    }

    public static BounceGeometry.Clearance clipUp(Box box, List<VoxelShape> colliders, double horizon) {
        Objects.requireNonNull(box, "box");
        Objects.requireNonNull(colliders, "colliders");
        if (!validHorizon(horizon)) {
            return unsupported(horizon, "unsupported-clearance-horizon");
        } else if (!validBox(box)) {
            return unsupported(horizon, "invalid-fall-flying-dimensions");
        } else {
            VoxelShape initial = VoxelShapes.cuboid(box);

            for (VoxelShape collider : colliders) {
                if (VoxelShapes.matchesAnywhere(initial, collider, BooleanBiFunction.AND)) {
                    return unsupported(horizon, "initial-collision-overlap");
                }
            }

            double clipped = VoxelShapes.calculateMaxOffset(Axis.Y, box, colliders, horizon);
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

    private static boolean validBox(Box box) {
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
