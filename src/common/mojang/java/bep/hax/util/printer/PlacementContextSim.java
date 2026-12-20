package bep.hax.util.printer;

import bep.hax.util.RotationUtils;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public class PlacementContextSim extends BlockPlaceContext {
    private final float simYaw;
    private final float simPitch;
    private final Vec3 look;

    public PlacementContextSim(Player player, InteractionHand hand, ItemStack stack, BlockHitResult hit, float yaw, float pitch) {
        super(player, hand, stack, hit);
        this.simYaw = Mth.wrapDegrees(yaw);
        this.simPitch = Mth.clamp(Mth.wrapDegrees(pitch), -90.0F, 90.0F);
        this.look = RotationUtils.getRotationVector(this.simPitch, this.simYaw);
    }

    private boolean ready() {
        return this.look != null;
    }

    private Direction[] orderedByNearest() {
        if (!this.ready()) {
            return Direction.orderedByNearest(this.getPlayer());
        } else {
            float f = this.simPitch * (float) (Math.PI / 180.0);
            float f1 = -this.simYaw * (float) (Math.PI / 180.0);
            float f2 = Mth.sin(f);
            float f3 = Mth.cos(f);
            float f4 = Mth.sin(f1);
            float f5 = Mth.cos(f1);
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

    public float getRotation() {
        return this.ready() ? this.simYaw : super.getRotation();
    }

    public Direction getHorizontalDirection() {
        return this.ready() ? Direction.fromYRot(this.simYaw) : super.getHorizontalDirection();
    }

    public Direction getNearestLookingDirection() {
        return this.ready() ? Direction.getApproximateNearest(this.look) : super.getNearestLookingDirection();
    }

    public Direction getNearestLookingVerticalDirection() {
        return this.ready() ? (this.simPitch < 0.0F ? Direction.UP : Direction.DOWN) : super.getNearestLookingVerticalDirection();
    }

    public Direction[] getNearestLookingDirections() {
        if (!this.ready()) {
            return super.getNearestLookingDirections();
        } else {
            Direction[] dirs = this.orderedByNearest();
            if (this.replacingClickedOnBlock()) {
                return dirs;
            } else {
                Direction opposite = this.getClickedFace().getOpposite();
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
