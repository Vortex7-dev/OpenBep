package bep.hax.util;

import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.util.PlayerInput;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.client.network.PendingUpdateManager;

public final class GrimUtils {
    private static int ghostSeq = 1000000;

    private GrimUtils() {
    }

    static boolean inputClickClean(PlayerInput in) {
        return !in.forward() && !in.backward() && !in.left() && !in.right() && !in.jump() && !in.sneak();
    }

    public static boolean inventoryClickClean() {
        return MeteorClient.mc.player != null && InventoryManager.getInstance().inventoryClickClean();
    }

    static boolean inventoryClickClean(PlayerInput input, boolean sprinting) {
        return inputClickClean(input) && !sprinting;
    }

    public static double[] getPossibleEyeHeights(PlayerEntity player) {
        float scale = (float)player.getAttributeValue(EntityAttributes.SCALE);
        double standing = 1.62 * scale;
        double sneaking = 1.27 * scale;
        double swimming = 0.4 * scale;

        return switch (player.getPose()) {
            case GLIDING, SPIN_ATTACK, SWIMMING -> new double[]{swimming, standing, sneaking};
            case CROUCHING -> new double[]{sneaking, standing, swimming};
            default -> new double[]{standing, sneaking, swimming};
        };
    }

    public static double closestEyeDistanceSqTo(PlayerEntity player, Box box) {
        Vec3d base = player.getEntityPos();
        double best = Double.MAX_VALUE;

        for (double h : getPossibleEyeHeights(player)) {
            Vec3d eye = base.add(0.0, h, 0.0);
            double cx = clamp(eye.x, box.minX, box.maxX);
            double cy = clamp(eye.y, box.minY, box.maxY);
            double cz = clamp(eye.z, box.minZ, box.maxZ);
            double d = eye.squaredDistanceTo(cx, cy, cz);
            if (d < best) {
                best = d;
            }
        }

        return best;
    }

    public static boolean sentAimHitsBlock(BlockPos pos) {
        return MeteorClient.mc.player != null && sentAimHitsBlock(pos, MeteorClient.mc.player.getBlockInteractionRange());
    }

    public static boolean sentAimHitsBlock(BlockPos pos, double reach) {
        if (MeteorClient.mc.player == null) {
            return false;
        } else {
            RotationUtils rotations = RotationUtils.getInstance();
            return rayHitsBox(
                MeteorClient.mc.player.getEntityPos(),
                getPossibleEyeHeights(MeteorClient.mc.player),
                rotations.getServerYaw(),
                rotations.getServerPitch(),
                reach,
                new Box(pos)
            );
        }
    }

    static boolean rayHitsBox(Vec3d base, double[] eyeHeights, float yaw, float pitch, double reach, Box box) {
        Vec3d direction = RotationUtils.getRotationVector(pitch, yaw);

        for (double height : eyeHeights) {
            Vec3d eye = base.add(0.0, height, 0.0);
            if (box.contains(eye) || box.raycast(eye, eye.add(direction.multiply(reach))).isPresent()) {
                return true;
            }
        }

        return false;
    }

    public static boolean cooldownResetLiftsAttackSlow(int protocol, int knockbackLevel, double attackSpeed) {
        return protocol == -1 || protocol >= 767 || protocol > 47 && knockbackLevel <= 0
            ? Double.isFinite(attackSpeed) && attackSpeed > 0.0 && 0.5F / (float)(1.0 / attackSpeed * 20.0) <= 0.9F
            : false;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static int nextSequence() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) {
            return 0;
        } else {
            PendingUpdateManager manager = mc.world.getPendingUpdateManager();
            int seq = manager.incrementSequence().getSequence();
            manager.close();
            return seq;
        }
    }

    public static synchronized int nextGhostSequence() {
        return ghostSeq++;
    }
}
