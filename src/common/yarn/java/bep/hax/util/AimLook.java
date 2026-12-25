package bep.hax.util;

import bep.hax.config.BepConfig;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult.Type;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.RaycastContext.FluidHandling;
import net.minecraft.world.RaycastContext.ShapeType;

// Look helpers shared by the stash mover, the stash sorter and AutoRegear.
public final class AimLook {
    private AimLook() {
    }

    /** The block face closest to the given point. */
    public static Direction nearestFace(BlockPos pos, Vec3d point) {
        double dx = point.x - (pos.getX() + 0.5);
        double dy = point.y - (pos.getY() + 0.5);
        double dz = point.z - (pos.getZ() + 0.5);
        double ax = Math.abs(dx);
        double ay = Math.abs(dy);
        double az = Math.abs(dz);
        if (ax >= ay && ax >= az) {
            return dx > 0.0 ? Direction.EAST : Direction.WEST;
        } else if (az >= ay) {
            return dz > 0.0 ? Direction.SOUTH : Direction.NORTH;
        } else {
            return dy > 0.0 ? Direction.UP : Direction.DOWN;
        }
    }

    /** Turns the player toward the angles by one rotation step; true when both are within 3 degrees. */
    public static boolean turnTowardsReal(ClientPlayerEntity player, float targetYaw, float targetPitch) {
        float maxStep = (float)BepConfig.getRotationTurnSpeed();
        if (maxStep <= 0.0F) {
            maxStep = 45.0F;
        }

        float curYaw = player.getYaw();
        float curPitch = player.getPitch();
        float dYaw = MathHelper.wrapDegrees(targetYaw - curYaw);
        float dPitch = targetPitch - curPitch;
        float newYaw = curYaw + MathHelper.clamp(dYaw, -maxStep, maxStep);
        float newPitch = MathHelper.clamp(curPitch + MathHelper.clamp(dPitch, -maxStep, maxStep), -90.0F, 90.0F);
        player.setYaw(newYaw);
        player.setPitch(newPitch);
        player.setHeadYaw(newYaw);
        return Math.abs(dYaw) <= 3.0F && Math.abs(dPitch) <= 3.0F;
    }

    /** Whether the player's look ray casts onto the same block as the given hit. */
    public static boolean lookingAt(ClientPlayerEntity player, ClientWorld world, BlockHitResult hit) {
        Vec3d eye = player.getEyePos();
        Vec3d end = eye.add(
            RotationUtils.getRotationVector(player.getPitch(), player.getYaw())
                .multiply(player.getBlockInteractionRange())
        );
        BlockHitResult look = world.raycast(new RaycastContext(eye, end, ShapeType.OUTLINE, FluidHandling.NONE, player));
        return look.getType() == Type.BLOCK && look.getBlockPos().equals(hit.getBlockPos());
    }
}
