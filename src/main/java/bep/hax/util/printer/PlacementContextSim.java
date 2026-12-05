package bep.hax.util.printer;

import bep.hax.util.RotationUtils;
import net.minecraft.util.Hand;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.hit.BlockHitResult;

public class PlacementContextSim extends ItemPlacementContext {
    private final float simYaw;
    private final float simPitch;
    private final Vec3d look;

    public PlacementContextSim(PlayerEntity player, Hand hand, ItemStack stack, BlockHitResult hit, float yaw, float pitch) {
        super(player, hand, stack, hit);
        this.simYaw = MathHelper.wrapDegrees(yaw);
        this.simPitch = MathHelper.clamp(MathHelper.wrapDegrees(pitch), -90.0F, 90.0F);
        this.look = RotationUtils.getRotationVector(this.simPitch, this.simYaw);
    }

    private boolean ready() {
        return this.look != null;
    }

    private Direction[] orderedByNearest() {
        if (!this.ready()) {
            return Direction.getEntityFacingOrder(this.getPlayer());
        } else {
            float f = this.simPitch * (float) (Math.PI / 180.0);
            float f1 = -this.simYaw * (float) (Math.PI / 180.0);
            float f2 = MathHelper.sin(f);
            float f3 = MathHelper.cos(f);
            float f4 = MathHelper.sin(f1);
            float f5 = MathHelper.cos(f1);
            boolean east = f4 > 0.0F;
            boolean up = f2 < 0.0F;
            boolean south = f5 > 0.0F;
            float f6 = east ? f4 : -f4;
            float f7 = up ? -f2 : f2;
            float f8 = south ? f5 : -f5;
            float f9 = f6 * f3;
            float f10 = f8 * f3;
            Direction dx = east ? Direction.EAST : Direction.WEST;
            Direction dy = up ? Direction.UP : Direction.DOWN;
            Direction dz = south ? Direction.SOUTH : Direction.NORTH;
            if (f6 > f8) {
                if (f7 > f9) {
                    return order(dy, dx, dz);
                } else {
                    return f10 > f7 ? order(dx, dz, dy) : order(dx, dy, dz);
                }
            } else if (f7 > f10) {
                return order(dy, dz, dx);
            } else {
                return f9 > f7 ? order(dz, dx, dy) : order(dz, dy, dx);
            }
        }
    }

    private static Direction[] order(Direction a, Direction b, Direction c) {
        return new Direction[]{a, b, c, c.getOpposite(), b.getOpposite(), a.getOpposite()};
    }

    public float getPlayerYaw() {
        return this.ready() ? this.simYaw : super.getPlayerYaw();
    }

    public Direction getHorizontalPlayerFacing() {
        return this.ready() ? Direction.fromHorizontalDegrees(this.simYaw) : super.getHorizontalPlayerFacing();
    }

    public Direction getPlayerLookDirection() {
        return this.ready() ? Direction.getFacing(this.look) : super.getPlayerLookDirection();
    }

    public Direction getVerticalPlayerLookDirection() {
        return this.ready() ? (this.simPitch < 0.0F ? Direction.UP : Direction.DOWN) : super.getVerticalPlayerLookDirection();
    }

    public Direction[] getPlacementDirections() {
        if (!this.ready()) {
            return super.getPlacementDirections();
        } else {
            Direction[] dirs = this.orderedByNearest();
            if (this.canReplaceExisting()) {
                return dirs;
            } else {
                Direction opposite = this.getSide().getOpposite();
                int i = 0;

                while (i < dirs.length && dirs[i] != opposite) {
                    i++;
                }

                if (i > 0) {
                    System.arraycopy(dirs, 0, dirs, 1, i);
                    dirs[0] = opposite;
                }

                return dirs;
            }
        }
    }
}
