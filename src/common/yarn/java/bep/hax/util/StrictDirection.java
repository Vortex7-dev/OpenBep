package bep.hax.util;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * Strict block placement direction filter. Central setting lives in the
 * AntiCheat module; PlacementUtils.getSupportHit consults it so every module that
 * places through the shared helper picks a face the anticheat accepts.
 */
public final class StrictDirection {
    private static final Direction[] ORDER = {
        Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP
    };
    private static final float[] BODY_SAMPLE_HEIGHTS = {1.62F, 1.27F, 0.4F};

    private static volatile Mode mode = Mode.OFF;

    private StrictDirection() {
    }

    public static Mode getMode() {
        return mode;
    }

    public static void setMode(Mode value) {
        mode = value == null ? Mode.OFF : value;
    }

    public static List<Direction> allowed(BlockPos pos) {
        List<Direction> directions = new ArrayList<>(ORDER.length);
        for (Direction direction : ORDER) {
            directions.add(direction);
        }

        Mode current = mode;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (current == Mode.OFF || mc.world == null || mc.player == null) {
            return directions;
        }

        World world = mc.world;
        if (current == Mode.NCP) {
            for (Direction direction : ORDER) {
                BlockPos neighbor = pos.offset(direction);
                BlockState state = world.getBlockState(neighbor);
                if (!state.isReplaceable() && state.isOpaqueFullCube()) {
                    directions.remove(direction);
                }
            }
        }

        if (pos.getY() + 1 > world.getBottomY() + world.getHeight() - 1) {
            directions.remove(Direction.UP);
        }

        Vec3d eye = mc.player.getEyePos();
        double deltaX = eye.x - (pos.getX() + 0.5);
        double deltaZ = eye.z - (pos.getZ() + 0.5);
        if (deltaX > 0.5) {
            directions.remove(Direction.WEST);
        } else if (deltaX < -0.5) {
            directions.remove(Direction.EAST);
        } else {
            directions.remove(Direction.WEST);
            directions.remove(Direction.EAST);
        }

        if (deltaZ > 0.5) {
            directions.remove(Direction.NORTH);
        } else if (deltaZ < -0.5) {
            directions.remove(Direction.SOUTH);
        } else {
            directions.remove(Direction.NORTH);
            directions.remove(Direction.SOUTH);
        }

        if (current == Mode.GRIM) {
            double scale = mc.player.getAttributeValue(EntityAttributes.SCALE);
            boolean sampleAbove = true;
            boolean sampleBelow = true;
            for (float height : BODY_SAMPLE_HEIGHTS) {
                double sampleY = mc.player.getY() + height * scale;
                if (sampleY > pos.getY() + 1) {
                    sampleAbove = false;
                }

                if (sampleY < pos.getY()) {
                    sampleBelow = false;
                }
            }

            if (sampleAbove) {
                directions.remove(Direction.UP);
            }

            if (sampleBelow) {
                directions.remove(Direction.DOWN);
            }
        } else {
            if (eye.y < pos.getY()) {
                directions.remove(Direction.UP);
            }

            if (eye.y > pos.getY()) {
                directions.remove(Direction.DOWN);
            }
        }

        return directions;
    }

    public enum Mode {
        OFF,
        NCP,
        GRIM
    }
}
