package bep.hax.util;

import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class GrimUtils {
    private static int ghostSeq = 1000000;

    private GrimUtils() {
    }

    static boolean inputClickClean(Input in) {
        return !in.forward() && !in.backward() && !in.left() && !in.right() && !in.jump() && !in.shift();
    }

    public static boolean inventoryClickClean() {
        return MeteorClient.mc.player != null && InventoryManager.getInstance().inventoryClickClean();
    }

    static boolean inventoryClickClean(Input input, boolean sprinting) {
        return inputClickClean(input) && !sprinting;
    }

    public static double[] getPossibleEyeHeights(Player player) {
        float scale = (float)player.getAttributeValue(Attributes.SCALE);
        double standing = 1.62 * scale;
        double sneaking = 1.27 * scale;
        double swimming = 0.4 * scale;

        return switch (player.getPose()) {
            case FALL_FLYING, SPIN_ATTACK, SWIMMING -> new double[]{swimming, standing, sneaking};
            case CROUCHING -> new double[]{sneaking, standing, swimming};
            default -> new double[]{standing, sneaking, swimming};
        };
    }

    public static double closestEyeDistanceSqTo(Player player, AABB box) {
        Vec3 base = player.position();
        double best = Double.MAX_VALUE;

        for (double h : getPossibleEyeHeights(player)) {
            Vec3 eye = base.add(0.0, h, 0.0);
            double cx = clamp(eye.x, box.minX, box.maxX);
            double cy = clamp(eye.y, box.minY, box.maxY);
            double cz = clamp(eye.z, box.minZ, box.maxZ);
            double d = eye.distanceToSqr(cx, cy, cz);
            if (d < best) {
                best = d;
            }
        }

        return best;
    }

    public static boolean sentAimHitsBlock(BlockPos pos) {
        return MeteorClient.mc.player != null && sentAimHitsBlock(pos, MeteorClient.mc.player.blockInteractionRange());
    }

    public static boolean sentAimHitsBlock(BlockPos pos, double reach) {
        if (MeteorClient.mc.player == null) {
            return false;
        } else {
            RotationUtils rotations = RotationUtils.getInstance();
            return rayHitsBox(
                MeteorClient.mc.player.position(),
                getPossibleEyeHeights(MeteorClient.mc.player),
                rotations.getServerYaw(),
                rotations.getServerPitch(),
                reach,
                new AABB(pos)
            );
        }
    }

    static boolean rayHitsBox(Vec3 base, double[] eyeHeights, float yaw, float pitch, double reach, AABB box) {
        Vec3 direction = RotationUtils.getRotationVector(pitch, yaw);

        for (double height : eyeHeights) {
            Vec3 eye = base.add(0.0, height, 0.0);
            if (box.contains(eye) || box.clip(eye, eye.add(direction.scale(reach))).isPresent()) {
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
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return 0;
        } else {
            BlockStatePredictionHandler manager = mc.level.getBlockStatePredictionHandler();
            int seq = manager.startPredicting().currentSequence();
            manager.close();
            return seq;
        }
    }

    public static synchronized int nextGhostSequence() {
        return ghostSeq++;
    }
}
