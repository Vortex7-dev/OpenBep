package bep.hax.util;

import bep.hax.config.BepConfig;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

// Look helpers shared by the stash mover and AutoRegear.
public final class AimLook {
    private AimLook() {
    }

    /** The block face closest to the given point. */
    public static Direction nearestFace(BlockPos pos, Vec3 point) {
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
    public static boolean turnTowardsReal(LocalPlayer player, float targetYaw, float targetPitch) {
        float maxStep = (float)BepConfig.getRotationTurnSpeed();
        if (maxStep <= 0.0F) {
            maxStep = 45.0F;
        }

        float curYaw = player.getYRot();
        float curPitch = player.getXRot();
        float dYaw = Mth.wrapDegrees(targetYaw - curYaw);
        float dPitch = targetPitch - curPitch;
        float newYaw = curYaw + Mth.clamp(dYaw, -maxStep, maxStep);
        float newPitch = Mth.clamp(curPitch + Mth.clamp(dPitch, -maxStep, maxStep), -90.0F, 90.0F);
        player.setYRot(newYaw);
        player.setXRot(newPitch);
        player.setYHeadRot(newYaw);
        return Math.abs(dYaw) <= 3.0F && Math.abs(dPitch) <= 3.0F;
    }
}
