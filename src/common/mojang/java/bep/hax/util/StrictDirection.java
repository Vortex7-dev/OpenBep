package bep.hax.util;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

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
        Minecraft mc = Minecraft.getInstance();
        if (current == Mode.OFF || mc.level == null || mc.player == null) {
            return directions;
        }

        Level level = mc.level;
        if (current == Mode.NCP) {
            for (Direction direction : ORDER) {
                BlockPos neighbor = pos.relative(direction);
                BlockState state = level.getBlockState(neighbor);
                if (!state.canBeReplaced() && state.isSolidRender()) {
                    directions.remove(direction);
                }
            }
        }

        if (pos.getY() + 1 > level.getMaxY()) {
            directions.remove(Direction.UP);
        }

        Vec3 eye = mc.player.getEyePosition();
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
            double scale = mc.player.getAttributeValue(Attributes.SCALE);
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
